package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.ProjectionType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.render.state.SimpleGuiElementRenderState;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.ProjectionMatrix2;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.TextureSetup;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.util.Util;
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
 * What's behind frosted glass. Something is drawn once more into a small picture of its own, and that's made smaller and larger again until it's soft.
 * All of it uses the game's own way to draw menus, so there's no shader another mod could trip over, and the pictures are so small that it costs next to nothing.
 */
final class Frost {
    /** Pixels for each of the phone's, in the first picture. Every next one is half as large. */
    private static final int SHARP = 4, LEVELS = 5;
    private static final int HEIGHT = Canvas.HEIGHT * SHARP;

    /** Everything the graphics chip needs for it, once for all of them. */
    private static final class Kit {
        private static final ProjectionMatrix2 WHOLE = new ProjectionMatrix2("oPhone frost", 1000, 11000, true), STILL = new ProjectionMatrix2("oPhone still", 1000, 11000, true), ONE = new ProjectionMatrix2("oPhone frost blur", 1000, 11000, true);
        private static final Map<VertexFormat, BufferAllocator> MEMORY = new HashMap<>();
    }

    private record Piece(RenderPipeline pipeline, TextureSetup setup, int first, int corners) {
    }

    /** All of it for one width of the glass. */
    private static final class Pictures {
        final int width;
        final GpuTextureView[] views = new GpuTextureView[LEVELS];
        /** The way back up, from the softest one on, and a much lighter one. */
        final GpuTextureView[] smooth = new GpuTextureView[3];

        Pictures(int width) {
            this.width = width;
            for (int i = 0; i < LEVELS; i++) views[i] = RenderSystem.getDevice().createTextureView(texture(width >> i, HEIGHT >> i));
            for (int i = 0; i < 3; i++) smooth[i] = RenderSystem.getDevice().createTextureView(texture(width >> 2, HEIGHT >> 2));
        }
    }

    /** By how wide the glass was. Hardly anybody's ever has more than two widths, so they all stay. */
    private final Map<Integer, Pictures> all = new HashMap<>();
    private GpuTextureView[] views = new GpuTextureView[LEVELS], smooth = new GpuTextureView[3];
    private int width;
    private long last = -1000;
    private @Nullable Object seen;

    /** Whether there's something to look at. */
    boolean ready() {
        return seen != null;
    }

    /** Next time it's drawn again, whatever it was. */
    void forget() {
        seen = null;
    }

    /** Very soft, like behind the controls. It's upside down, like everything the graphics chip draws. */
    GpuTextureView soft() {
        return smooth[0];
    }

    /** A little less, for glass on a wallpaper. */
    GpuTextureView light() {
        return smooth[1];
    }

    /** One dot for each of the phone's pixels, light enough to write with. */
    GpuTextureView shine() {
        return smooth[2];
    }

    /** The picture itself, half as large with every step. */
    GpuTextureView step(int step) {
        return views[step];
    }

    /**
     * Looks at it again if it's time for that.
     *
     * @param what  anything that's equal as long as it's the same thing
     * @param every how many milliseconds it stays as it is, or -1 for as long as it's the same thing
     */
    void take(Object what, int every, Consumer<Canvas> drawing) {
        long now = Util.getMeasuringTimeMs();
        if (what.equals(seen) && width == Canvas.WIDTH && (every < 0 || now - last < every)) return;
        seen = what;
        last = now;
        prepare();
        draw(parts(SHARP, drawing));
    }

    /** Everything that's drawn, on glass that fills the whole picture. */
    private static List<SimpleGuiElementRenderState> parts(int sharp, Consumer<Canvas> drawing) {
        List<SimpleGuiElementRenderState> parts = new ArrayList<>();
        Pose pose = new Pose((Pose.MIDDLE_X - Canvas.X) * sharp, (Pose.MIDDLE_Y - Canvas.Y) * sharp, sharp, 0, 0, 0);
        Canvas canvas = new Canvas(new Paint(parts::add, pose, 1), null);
        drawing.accept(canvas);
        canvas.paint.finish();
        return parts;
    }

    /** Only the picture, not soft at all. It has to be as large as the glass, times how sharp it is. */
    static void still(GpuTextureView to, int sharp, Consumer<Canvas> drawing) {
        Map<VertexFormat, Counted> corners = new HashMap<>();
        List<Piece> pieces = collect(parts(sharp, drawing), corners);
        Map<VertexFormat, GpuBuffer> buffers = new HashMap<>();
        List<BuiltBuffer> made = new ArrayList<>();
        int most = upload(corners, buffers, made);
        if (most == 0) return;
        var order = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
        GpuBuffer indices = order.getIndexBuffer(most);
        RenderSystem.backupProjectionMatrix();
        try {
            GpuBufferSlice where = RenderSystem.getDynamicUniforms().write(new Matrix4f().setTranslation(0, 0, -11000), new Vector4f(1), new Vector3f(), new Matrix4f());
            RenderSystem.setProjectionMatrix(Kit.STILL.set(Canvas.WIDTH * sharp, Canvas.HEIGHT * sharp), ProjectionType.ORTHOGRAPHIC);
            try (RenderPass pass = pass(to, where)) {
                pass.setIndexBuffer(indices, order.getIndexType());
                put(pass, pieces, buffers);
            }
        } finally {
            RenderSystem.restoreProjectionMatrix();
            made.forEach(BuiltBuffer::close);
        }
    }

    private void prepare() {
        if (width == Canvas.WIDTH) return;
        width = Canvas.WIDTH;
        Pictures now = all.computeIfAbsent(width, one -> new Pictures(one * SHARP));
        views = now.views;
        smooth = now.smooth;
    }

    static GpuTexture texture(int width, int height) {
        return RenderSystem.getDevice().createTexture("oPhone frost", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST, TextureFormat.RGBA8, width, height, 1, 1);
    }

    /** The game's own way to collect corners doesn't tell how many there are yet. */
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

    private static List<Piece> collect(List<SimpleGuiElementRenderState> parts, Map<VertexFormat, Counted> corners) {
        List<Piece> pieces = new ArrayList<>();
        for (SimpleGuiElementRenderState part : parts) {
            VertexFormat format = part.pipeline().getVertexFormat();
            Counted to = corners.computeIfAbsent(format, Counted::new);
            int before = to.count;
            part.setupVertices(to);
            if (to.count > before) pieces.add(new Piece(part.pipeline(), part.textureSetup(), before, to.count - before));
        }
        return pieces;
    }

    /** @return how many indices the largest of them needs */
    private static int upload(Map<VertexFormat, Counted> corners, Map<VertexFormat, GpuBuffer> buffers, List<BuiltBuffer> made) {
        int most = 0;
        for (var one : corners.entrySet()) {
            BuiltBuffer built = one.getValue().to.endNullable();
            if (built == null) continue;
            made.add(built);
            buffers.put(one.getKey(), one.getKey().uploadImmediateVertexBuffer(built.getBuffer()));
            most = Math.max(most, built.getDrawParameters().indexCount());
        }
        return most;
    }

    private static void put(RenderPass pass, List<Piece> pieces, Map<VertexFormat, GpuBuffer> buffers) {
        for (Piece piece : pieces) {
            pass.setPipeline(piece.pipeline);
            pass.setVertexBuffer(0, buffers.get(piece.pipeline.getVertexFormat()));
            if (piece.setup.texure0() != null) pass.bindTexture("Sampler0", piece.setup.texure0(), piece.setup.sampler0());
            if (piece.setup.texure1() != null) pass.bindTexture("Sampler1", piece.setup.texure1(), piece.setup.sampler1());
            if (piece.setup.texure2() != null) pass.bindTexture("Sampler2", piece.setup.texure2(), piece.setup.sampler2());
            pass.drawIndexed(piece.first, 0, piece.corners / 4 * 6, 1);
        }
    }

    private void draw(List<SimpleGuiElementRenderState> parts) {
        Map<VertexFormat, Counted> corners = new HashMap<>();
        List<Piece> pieces = collect(parts, corners);
        Counted blur = corners.computeIfAbsent(VertexFormats.POSITION_TEXTURE_COLOR, Counted::new);
        int first = blur.count;
        int wide = width * SHARP;
        for (int i = 1; i < LEVELS; i++) soften(blur, wide >> i - 1, HEIGHT >> i - 1, 1);
        // The two results, from the softest picture and the one before.
        soften(blur, wide >> LEVELS - 1, HEIGHT >> LEVELS - 1, 1);
        soften(blur, wide >> LEVELS - 2, HEIGHT >> LEVELS - 2, 1);
        // For the last one: the picture, half of it once more on top of that, and then white.
        int bright = blur.count;
        whole(blur, 0xFFFFFFFF);
        whole(blur, 0xFF6E6E6E);
        Counted plain = corners.computeIfAbsent(VertexFormats.POSITION_COLOR, Counted::new);
        int white = plain.count;
        for (float[] at : new float[][]{{0, 0}, {0, 1}, {1, 1}, {1, 0}}) plain.vertex(at[0], at[1], 0).color(0x80FFFFFF);

        Map<VertexFormat, GpuBuffer> buffers = new HashMap<>();
        List<BuiltBuffer> made = new ArrayList<>();
        int most = upload(corners, buffers, made);
        var order = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
        GpuBuffer indices = order.getIndexBuffer(most);
        RenderSystem.backupProjectionMatrix();
        try {
            GpuBufferSlice where = RenderSystem.getDynamicUniforms().write(new Matrix4f().setTranslation(0, 0, -11000), new Vector4f(1), new Vector3f(), new Matrix4f());
            RenderSystem.setProjectionMatrix(Kit.WHOLE.set(wide, HEIGHT), ProjectionType.ORTHOGRAPHIC);
            try (RenderPass pass = pass(views[0], where)) {
                pass.setIndexBuffer(indices, order.getIndexType());
                put(pass, pieces, buffers);
            }
            RenderSystem.setProjectionMatrix(Kit.ONE.set(1, 1), ProjectionType.ORTHOGRAPHIC);
            for (int i = 1; i < LEVELS + 2; i++) {
                GpuTextureView from = i < LEVELS ? views[i - 1] : views[LEVELS - 1 - (i - LEVELS)], to = i < LEVELS ? views[i] : smooth[i - LEVELS];
                try (RenderPass pass = pass(to, where)) {
                    pass.setPipeline(RenderPipelines.GUI_TEXTURED);
                    pass.setVertexBuffer(0, buffers.get(VertexFormats.POSITION_TEXTURE_COLOR));
                    pass.setIndexBuffer(indices, order.getIndexType());
                    pass.bindTexture("Sampler0", from, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
                    pass.drawIndexed(first + (i - 1) * 16, 0, 24, 1);
                }
            }
            try (RenderPass pass = pass(smooth[2], where)) {
                pass.setIndexBuffer(indices, order.getIndexType());
                pass.setPipeline(RenderPipelines.GUI_TEXTURED);
                pass.setVertexBuffer(0, buffers.get(VertexFormats.POSITION_TEXTURE_COLOR));
                pass.bindTexture("Sampler0", smooth[0], RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
                pass.drawIndexed(bright, 0, 6, 1);
                pass.setPipeline(Paint.LIGHT);
                pass.bindTexture("Sampler0", smooth[0], RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
                pass.drawIndexed(bright + 4, 0, 6, 1);
                pass.setPipeline(RenderPipelines.GUI);
                pass.setVertexBuffer(0, buffers.get(VertexFormats.POSITION_COLOR));
                pass.drawIndexed(white, 0, 6, 1);
            }
        } finally {
            RenderSystem.restoreProjectionMatrix();
            made.forEach(BuiltBuffer::close);
        }
    }

    private static RenderPass pass(GpuTextureView to, GpuBufferSlice where) {
        RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "oPhone frost", to, OptionalInt.of(0xFF000000), null, OptionalDouble.empty());
        RenderSystem.bindDefaultUniforms(pass);
        pass.setUniform("DynamicTransforms", where);
        return pass;
    }

    /** Four times the same picture, each a little to one side. Every next one covers less, so in the end there's equally much of all of them. */
    private static void soften(VertexConsumer to, int width, int height, float far) {
        float x = far / width, y = far / height;
        for (int i = 0; i < 4; i++) {
            float right = (i & 1) * 2 - 1, down = (i >> 1) * 2 - 1;
            int color = Math.round(255F / (i + 1)) << 24 | 0xFFFFFF;
            float u1 = right * x, u2 = 1 + right * x, v1 = 1 + down * y, v2 = down * y;
            to.vertex(0, 0, 0).texture(u1, v1).color(color);
            to.vertex(0, 1, 0).texture(u1, v2).color(color);
            to.vertex(1, 1, 0).texture(u2, v2).color(color);
            to.vertex(1, 0, 0).texture(u2, v1).color(color);
        }
    }

    private static void whole(VertexConsumer to, int color) {
        to.vertex(0, 0, 0).texture(0, 1).color(color);
        to.vertex(0, 1, 0).texture(0, 0).color(color);
        to.vertex(1, 1, 0).texture(1, 0).color(color);
        to.vertex(1, 0, 0).texture(1, 1).color(color);
    }

    void close() {
        seen = null;
        for (Pictures one : all.values()) {
            for (GpuTextureView view : one.views) shut(view);
            for (GpuTextureView view : one.smooth) shut(view);
        }
        all.clear();
        width = 0;
    }

    private static void shut(GpuTextureView view) {
        view.close();
        view.texture().close();
    }
}
