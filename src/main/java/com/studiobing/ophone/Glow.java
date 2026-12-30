package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.systems.ProjectionType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.DynamicUniforms;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.render.BlockRenderLayer;
import net.minecraft.client.render.RawProjectionMatrix;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Vec3d;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * The light of the flashlight on the blocks. They're drawn once more on top of the finished world, only as bright as the light on them is. It compares how far
 * away everything is with what's on the screen already, so it works next to every mod that draws the world in its own way.
 */
final class Glow {
    private static final RenderPipeline LIGHT = RenderPipeline.builder(RenderPipelines.TRANSFORMS_PROJECTION_FOG_SNIPPET).withLocation(OPhone.id("pipeline/beam"))
        .withVertexShader(OPhone.id("core/beam")).withFragmentShader(OPhone.id("core/beam")).withSampler("Sampler0").withSampler("Sampler1").withSampler("Sampler2")
        .withVertexFormat(VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL, VertexFormat.DrawMode.QUADS)
        .withBlend(new BlendFunction(SourceFactor.ONE, DestFactor.ONE)).withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false).withCull(true).build();
    private static final BlockRenderLayer[] SOLID = {BlockRenderLayer.SOLID, BlockRenderLayer.CUTOUT}, CLEAR = {BlockRenderLayer.TRANSLUCENT, BlockRenderLayer.TRIPWIRE};

    final Scenery scenery = new Scenery(Beam.FAR, 3);
    private final RawProjectionMatrix lens = new RawProjectionMatrix("oPhone flashlight");

    /**
     * @param eye   where it's seen from
     * @param solid whether to light everything that nobody can look through, and clear for the rest
     */
    void draw(ClientWorld world, Vec3d eye, Matrix4f turn, Matrix4f projection, GpuTextureView color, GpuTextureView depth, Vec3d from, Vector3f aim, float far, float strong, float spot, float spill, boolean solid, boolean clear) {
        scenery.reach = Math.min(Beam.FAR, far + 2);
        List<Scenery.Section> sections = scenery.seen(world, eye, new FrustumIntersection(new Matrix4f(projection).mul(turn)));
        // Only what the cone can touch.
        sections.removeIf(one -> {
            float x = (float) (one.x * 16 + 8 - from.x), y = (float) (one.y * 16 + 8 - from.y), z = (float) (one.z * 16 + 8 - from.z), away = (float) Math.sqrt(x * x + y * y + z * z);
            return away > far + 14 || away > 28 && (x * aim.x + y * aim.y + z * aim.z) / away < 0.1F;
        });
        if (sections.isEmpty()) return;
        int most = 0;
        for (Scenery.Section one : sections) for (Scenery.Part part : one.parts.values()) most = Math.max(most, part.count());
        if (most == 0) return;
        Matrix4f how = new Matrix4f();
        how.setColumn(0, new Vector4f(aim, strong * 1.75F));
        how.setColumn(1, new Vector4f((float) (from.x - eye.x), (float) (from.y - eye.y), (float) (from.z - eye.z), far));
        how.setColumn(2, new Vector4f(spot, spill, 0, 0));
        var places = new DynamicUniforms.TransformsValue[sections.size()];
        for (int i = 0; i < places.length; i++) {
            Scenery.Section one = sections.get(i);
            places[i] = new DynamicUniforms.TransformsValue(turn, new Vector4f(1), new Vector3f((float) (one.x * 16 - eye.x), (float) (one.y * 16 - eye.y), (float) (one.z * 16 - eye.z)), how);
        }
        GpuBufferSlice[] slices = RenderSystem.getDynamicUniforms().writeTransforms(places);
        var order = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
        GpuBuffer indices = order.getIndexBuffer(most);
        MinecraftClient client = MinecraftClient.getInstance();
        GpuTextureView atlas = client.getTextureManager().getTexture(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE).getGlTextureView(), light = client.gameRenderer.getLightmapTextureManager().getGlTextureView();
        var samplers = RenderSystem.getSamplerCache();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(lens.set(projection), ProjectionType.PERSPECTIVE);
        // Without anything to compare with by itself, as the depth is one of the pictures here.
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "oPhone flashlight", color, OptionalInt.empty(), null, OptionalDouble.empty())) {
            pass.setPipeline(LIGHT);
            RenderSystem.bindDefaultUniforms(pass);
            pass.bindTexture("Sampler0", atlas, samplers.get(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.NEAREST, true));
            pass.bindTexture("Sampler1", depth, samplers.get(FilterMode.NEAREST));
            pass.bindTexture("Sampler2", light, samplers.get(FilterMode.LINEAR));
            pass.setIndexBuffer(indices, order.getIndexType());
            for (BlockRenderLayer[] layers : new BlockRenderLayer[][]{solid ? SOLID : new BlockRenderLayer[0], clear ? CLEAR : new BlockRenderLayer[0]}) {
                for (int i = 0; i < places.length; i++) {
                    pass.setUniform("DynamicTransforms", slices[i]);
                    for (BlockRenderLayer layer : layers) {
                        Scenery.Part part = sections.get(i).parts.get(layer);
                        if (part == null) continue;
                        pass.setVertexBuffer(0, part.corners());
                        pass.drawIndexed(0, 0, part.count(), 1);
                    }
                }
            }
        } finally {
            RenderSystem.restoreProjectionMatrix();
        }
    }

    void close() {
        scenery.forget();
        scenery.stop();
        lens.close();
    }
}
