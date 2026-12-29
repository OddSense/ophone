package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.ProjectionType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.render.state.SimpleGuiElementRenderState;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.ProjectionMatrix2;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.texture.TextureSetup;
import net.minecraft.client.util.BufferAllocator;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Consumer;

/**
 * Something the phone draws that isn't for the window but for a video. The canvas is the same as everywhere, and the glass is as wide as the picture.
 * Everything's drawn in the game's own way to draw menus, like {@link Frost} does.
 */
final class Easel implements AutoCloseable {
    /** Once for all of them, as only one draws at a time. */
    private static final class Kit {
        private static final ProjectionMatrix2 WHOLE = new ProjectionMatrix2("oPhone easel", 1000, 11000, true);
        private static final Map<VertexFormat, BufferAllocator> MEMORY = new HashMap<>();
    }

    private record Piece(RenderPipeline pipeline, TextureSetup setup, int first, int corners) {
    }

    final int width, height;
    private @Nullable GpuTexture picture;
    private @Nullable GpuTextureView view;
    private final List<SimpleGuiElementRenderState> parts = new ArrayList<>();

    Easel(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /** How high it is on the glass, from its top on. */
    static float high(int width, int height) {
        return (float) Canvas.WIDTH * height / width;
    }

    @Nullable GpuTexture picture() {
        return picture;
    }

    /** It's upside down, like everything the graphics chip draws. */
    @Nullable GpuTextureView view() {
        return view;
    }

    /** @param drawing fills the glass from its left side to its right one, and from its top as far down as the picture goes */
    void draw(Consumer<Canvas> drawing) {
        var device = RenderSystem.getDevice();
        if (picture == null) {
            picture = device.createTexture("oPhone easel", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST, TextureFormat.RGBA8, width, height, 1, 1);
            view = device.createTextureView(picture);
        }
        float scale = (float) width / Canvas.WIDTH;
        parts.clear();
        Pose pose = new Pose((Pose.WIDTH / 2F - Canvas.X) * scale, (Pose.HEIGHT / 2F - Canvas.Y) * scale, scale, 0, 0, 0);
        Canvas canvas = new Canvas(new Paint(parts::add, pose, 1), null);
        // The picture has no round corners.
        canvas.window(Canvas.Y, Canvas.BOTTOM, 0);
        drawing.accept(canvas);
        canvas.paint.finish();
        paint();
    }

    /** Counts the corners while they're collected, as the game's own way to do that doesn't tell. */
    private static final class Counted implements VertexConsumer {
        private final BufferBuilder to;
        private int count;

        private Counted(VertexFormat format) {
            to = new BufferBuilder(Kit.MEMORY.computeIfAbsent(format, one -> new BufferAllocator(256 * 1024)), VertexFormat.DrawMode.QUADS, format);
        }

        @Override
        public VertexConsumer vertex(float x, float y, float z) {
            count++;
            to.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            to.color(red, green, blue, alpha);
            return this;
        }

        @Override
        public VertexConsumer color(int argb) {
            to.color(argb);
            return this;
        }

        @Override
        public VertexConsumer texture(float u, float v) {
            to.texture(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlay(int u, int v) {
            to.overlay(u, v);
            return this;
        }

        @Override
        public VertexConsumer light(int u, int v) {
            to.light(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            to.normal(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer lineWidth(float width) {
            to.lineWidth(width);
            return this;
        }
    }

    private void paint() {
        Map<VertexFormat, Counted> corners = new HashMap<>();
        List<Piece> pieces = new ArrayList<>(parts.size());
        for (SimpleGuiElementRenderState part : parts) {
            Counted to = corners.computeIfAbsent(part.pipeline().getVertexFormat(), Counted::new);
            int before = to.count;
            part.setupVertices(to);
            if (to.count > before) pieces.add(new Piece(part.pipeline(), part.textureSetup(), before, to.count - before));
        }
        parts.clear();
        Map<VertexFormat, GpuBuffer> buffers = new HashMap<>();
        List<BuiltBuffer> made = new ArrayList<>();
        int most = 6;
        for (var one : corners.entrySet()) {
            BuiltBuffer built = one.getValue().to.endNullable();
            if (built == null) continue;
            made.add(built);
            buffers.put(one.getKey(), one.getKey().uploadImmediateVertexBuffer(built.getBuffer()));
            most = Math.max(most, built.getDrawParameters().indexCount());
        }
        var order = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
        GpuBuffer indices = order.getIndexBuffer(most);
        RenderSystem.backupProjectionMatrix();
        try {
            GpuBufferSlice where = RenderSystem.getDynamicUniforms().write(new Matrix4f().setTranslation(0, 0, -11000), new Vector4f(1), new Vector3f(), new Matrix4f());
            RenderSystem.setProjectionMatrix(Kit.WHOLE.set(width, height), ProjectionType.ORTHOGRAPHIC);
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "oPhone easel", view, OptionalInt.of(0xFF000000), null, OptionalDouble.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", where);
                pass.setIndexBuffer(indices, order.getIndexType());
                for (Piece piece : pieces) {
                    pass.setPipeline(piece.pipeline);
                    pass.setVertexBuffer(0, buffers.get(piece.pipeline.getVertexFormat()));
                    if (piece.setup.texure0() != null) pass.bindTexture("Sampler0", piece.setup.texure0(), piece.setup.sampler0());
                    if (piece.setup.texure1() != null) pass.bindTexture("Sampler1", piece.setup.texure1(), piece.setup.sampler1());
                    if (piece.setup.texure2() != null) pass.bindTexture("Sampler2", piece.setup.texure2(), piece.setup.sampler2());
                    pass.drawIndexed(piece.first, 0, piece.corners / 4 * 6, 1);
                }
            }
        } finally {
            RenderSystem.restoreProjectionMatrix();
            made.forEach(BuiltBuffer::close);
        }
    }

    @Override
    public void close() {
        if (view != null) view.close();
        if (picture != null) picture.close();
        view = null;
        picture = null;
    }
}
