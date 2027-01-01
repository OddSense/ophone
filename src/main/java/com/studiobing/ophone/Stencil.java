package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RawProjectionMatrix;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Finds out which pixels of a photo are whom, in the moment it's taken. Everybody who's in it is drawn once more without the world, and wherever that's as far
 * away as what's in the photo, it's them. So it's right up to the last pixel, also behind a fence, and with whatever somebody wears or holds. It happens once
 * for each photo with somebody in it, and nothing of it is left after that. Whoever's invisible isn't drawn here, and whoever the game hasn't drawn isn't
 * found, so nobody's given away.
 */
final class Stencil implements AutoCloseable {
    /** As high as it has to be, however large the window is. */
    private static final int HIGHEST = 1440;
    private static final RenderPipeline COMPARE = Gauge.pipeline("stencil", 3, "Alone");
    private static final int SIZE = 64 + 16;

    private @Nullable Gauge gauge;
    /** Whether what was measured belongs to the picture that's there now. */
    private boolean fresh;

    /** The world has just been drawn, and the game still knows how far away all of it is. */
    void measure(@Nullable GpuTextureView depth, @Nullable Sight sight) {
        if (depth == null || sight == null) return;
        if (gauge == null) gauge = new Gauge();
        gauge.read(depth, sight, List.of(), List.of());
        fresh = true;
    }

    boolean fresh() {
        return fresh;
    }

    /** How far away everything is, if that was measured for this picture. */
    @Nullable GpuTextureView far() {
        GpuTextureView far = fresh && gauge != null ? gauge.view() : null;
        fresh = false;
        return far;
    }

    /** Whoever can be lifted out of it: everybody and everything in there that isn't a block, the largest first. */
    private static List<Entity> who(Scene scene, ClientWorld world) {
        List<Thing> things = new ArrayList<>();
        for (Thing one : scene.things) if (one.seen && !one.invisible && one.number >= 0) things.add(one);
        things.sort(Comparator.comparingDouble((Thing one) -> (one.right - one.left) * (one.bottom - one.top)).reversed());
        Map<Integer, Entity> there = new HashMap<>();
        for (Entity one : world.getEntities()) there.put(one.getId(), one);
        List<Entity> all = new ArrayList<>();
        for (Thing one : things) {
            Entity real = one.self ? MinecraftClient.getInstance().player : there.get(one.number);
            if (real == null || real.isInvisible() || real.isSpectator() || real instanceof LivingEntity living && living.isDead()) continue;
            all.add(real);
            if (all.size() == Cutouts.MOST) break;
        }
        return all;
    }

    /**
     * @param far  how far away everything in the photo is, as {@link Gauge} writes it
     * @param hand what the player's own hand was drawn with after that, or null if there's none in the photo
     * @param to   gets a picture as large as the photo's shape with the number of whoever's there in its red, and nothing if there's nobody
     */
    void cut(@Nullable GpuTextureView far, Viewfinder finder, Scene scene, @Nullable GpuTextureView hand, Consumer<NativeImage> to) {
        Sight sight = finder.sight();
        ClientWorld world = MinecraftClient.getInstance().world;
        if (far == null || sight == null || world == null) return;
        List<Entity> who = who(scene, world);
        if (who.isEmpty()) return;
        int high = Math.min(HIGHEST, far.texture().getHeight(0)), wide = Math.round((float) far.texture().getWidth(0) * high / far.texture().getHeight(0));
        var device = RenderSystem.getDevice();
        int usage = GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST;
        GpuBuffer numbers = device.createBuffer(() -> "oPhone stencil", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, SIZE);
        try (GpuTexture color = device.createTexture("oPhone stencil", usage, TextureFormat.RGBA8, wide, high, 1, 1); GpuTexture depth = device.createTexture("oPhone stencil depth", usage, TextureFormat.DEPTH32, wide, high, 1, 1);
             GpuTexture found = Gauge.texture("stencil", wide, high); GpuTextureView colorView = device.createTextureView(color); GpuTextureView depthView = device.createTextureView(depth);
             GpuTextureView foundView = device.createTextureView(found); RawProjectionMatrix projection = new RawProjectionMatrix("oPhone stencil"); numbers) {
            device.createCommandEncoder().clearColorTexture(found, 0);
            Matrix4f back = new Matrix4f(sight.through()).mul(sight.turned()).invert();
            int number = 0;
            for (Entity one : who) {
                EntityRenderState state = finder.drawn(one);
                if (state == null) continue;
                alone(state, sight, projection, color, colorView, depth, depthView);
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    ByteBuffer data = stack.calloc(SIZE);
                    back.get(0, data);
                    data.putFloat(64, ++number).putFloat(68, hand == null ? 0 : 1);
                    device.createCommandEncoder().writeToBuffer(numbers.slice(), data);
                }
                Gauge.fill(COMPARE, foundView, "Alone", numbers.slice(), new FilterMode[]{FilterMode.NEAREST, FilterMode.NEAREST, FilterMode.NEAREST}, far, depthView, hand == null ? depthView : hand);
            }
            int[] part = Photos.part(wide, high, finder.crop());
            if (number > 0) Gauge.bring(found, part[0], part[1], part[2], part[3], to);
        }
    }

    /** Draws one of them from where the camera is, and nothing else. */
    private static void alone(EntityRenderState who, Sight sight, RawProjectionMatrix projection, GpuTexture color, GpuTextureView colorView, GpuTexture depth, GpuTextureView depthView) {
        var stack = RenderSystem.getModelViewStack();
        GpuBufferSlice lights = RenderSystem.getShaderLights();
        GpuTextureView colorBefore = RenderSystem.outputColorTextureOverride, depthBefore = RenderSystem.outputDepthTextureOverride;
        RenderSystem.backupProjectionMatrix();
        stack.pushMatrix();
        try {
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(color, 0, depth, 1);
            RenderSystem.setProjectionMatrix(projection.set(sight.through()), ProjectionType.PERSPECTIVE);
            stack.set(sight.turned());
            RenderSystem.outputColorTextureOverride = colorView;
            RenderSystem.outputDepthTextureOverride = depthView;
            Lens.everybody(List.of(who), List.of(), sight.eye(), sight.turned());
        } finally {
            RenderSystem.outputColorTextureOverride = colorBefore;
            RenderSystem.outputDepthTextureOverride = depthBefore;
            stack.popMatrix();
            RenderSystem.restoreProjectionMatrix();
            if (lights != null) RenderSystem.setShaderLights(lights);
        }
    }

    @Override
    public void close() {
        if (gauge != null) gauge.close();
        gauge = null;
        fresh = false;
    }
}
