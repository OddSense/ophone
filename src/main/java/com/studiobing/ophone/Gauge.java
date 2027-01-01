package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.math.Box;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Consumer;

/**
 * Measures how far away everything is that the camera sees. The game remembers that for everything it draws, and mods that draw the world in their own way
 * have to do so too, so nothing's guessed and nothing's drawn once more. It has to be read right after the world is drawn, because the hand comes next and
 * starts all over. That's put into a picture whose colors are numbers, as those can be brought back from the graphics chip.
 */
final class Gauge implements AutoCloseable {
    /** How many boxes there can be with somebody in them, and with something else. */
    static final int THEM = 4, OTHERS = 12;
    private static final int SIZE = 64 + 2 * 16 * (THEM + OTHERS);
    private static final RenderPipeline READ = pipeline("gauge", 1, "Who");
    private final GpuBuffer who = RenderSystem.getDevice().createBuffer(() -> "oPhone gauge", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, SIZE);
    private @Nullable GpuTexture picture;
    private @Nullable GpuTextureView view;

    /** Something that fills a whole picture. */
    static RenderPipeline pipeline(String shader, int pictures, String numbers) {
        var made = RenderPipeline.builder().withLocation(OPhone.id("pipeline/" + shader)).withVertexShader("core/screenquad").withFragmentShader(OPhone.id("core/" + shader))
            .withUniform(numbers, UniformType.UNIFORM_BUFFER).withoutBlend().withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false)
            .withVertexFormat(VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES);
        for (int i = 0; i < pictures; i++) made.withSampler("Sampler" + i);
        return made.build();
    }

    static void fill(RenderPipeline how, GpuTextureView to, String name, GpuBufferSlice numbers, FilterMode[] filters, GpuTextureView... from) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "oPhone portrait", to, OptionalInt.empty())) {
            pass.setPipeline(how);
            pass.setUniform(name, numbers);
            for (int i = 0; i < from.length; i++) pass.bindTexture("Sampler" + i, from[i], RenderSystem.getSamplerCache().get(filters[i]));
            pass.draw(0, 3);
        }
    }

    static GpuTexture texture(String name, int width, int height) {
        return RenderSystem.getDevice().createTexture("oPhone " + name, GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST, TextureFormat.RGBA8, width, height, 1, 1);
    }

    /** It's upside down, like everything the graphics chip draws. */
    @Nullable GpuTextureView view() {
        return view;
    }

    /**
     * @param depth  what the game has remembered, as large as its picture
     * @param sight  how that was drawn
     * @param them   boxes in the world with whoever the picture is of
     * @param others what's in those too, but isn't them, like the wall they lean on
     */
    void read(GpuTextureView depth, Sight sight, List<Box> them, List<Box> others) {
        int width = depth.texture().getWidth(0), height = depth.texture().getHeight(0);
        if (picture == null || picture.getWidth(0) != width || picture.getHeight(0) != height) {
            forget();
            picture = texture("gauge", width, height);
            view = RenderSystem.getDevice().createTextureView(picture);
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = stack.calloc(SIZE);
            new Matrix4f(sight.through()).mul(sight.turned()).invert().get(0, data);
            for (int i = 0; i < THEM + OTHERS; i++) {
                Box one = i < THEM ? i < them.size() ? them.get(i) : null : i - THEM < others.size() ? others.get(i - THEM) : null;
                if (one != null) put(data, i, one.offset(sight.eye().negate()));
                // Nothing is in one that ends before it starts.
                else data.putFloat(64 + i * 16, 1).putFloat(64 + (THEM + OTHERS + i) * 16, -1);
            }
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(who.slice(), data);
        }
        fill(READ, view, "Who", who.slice(), new FilterMode[]{FilterMode.NEAREST}, depth);
    }

    private static void put(ByteBuffer to, int at, Box box) {
        int least = 64 + at * 16, most = least + (THEM + OTHERS) * 16;
        to.putFloat(least, (float) box.minX).putFloat(least + 4, (float) box.minY).putFloat(least + 8, (float) box.minZ);
        to.putFloat(most, (float) box.maxX).putFloat(most + 4, (float) box.maxY).putFloat(most + 8, (float) box.maxZ);
    }

    /** Brings back what was measured last. */
    void take(Consumer<NativeImage> to) {
        if (picture != null) bring(picture, 0, 0, picture.getWidth(0), picture.getHeight(0), to);
    }

    /** Part of a picture from the graphics chip, the right way up. Nothing in it is clear. */
    static void bring(GpuTexture from, int x, int y, int width, int height, Consumer<NativeImage> to) {
        var device = RenderSystem.getDevice();
        int row = width * 4;
        // The game wants room for all of it, even for a part.
        GpuBuffer buffer = device.createBuffer(() -> "oPhone picture", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, 4L * from.getWidth(0) * from.getHeight(0));
        device.createCommandEncoder().copyTextureToBuffer(from, buffer, 0, () -> {
            NativeImage image = new NativeImage(width, height, false);
            try (buffer; var view = device.createCommandEncoder().mapBuffer(buffer, true, false)) {
                long start = MemoryUtil.memAddress(view.data()), into = image.imageId();
                for (int i = 0; i < height; i++) MemoryUtil.memCopy(start + (long) (height - 1 - i) * row, into + (long) i * row, row);
                for (long at = into + 3, end = into + (long) row * height; at < end; at += 4) MemoryUtil.memPutByte(at, (byte) 255);
            }
            to.accept(image);
        }, 0, x, y, width, height);
    }

    @Override
    public void close() {
        forget();
        who.close();
    }

    private void forget() {
        if (view != null) view.close();
        if (picture != null) picture.close();
        view = null;
        picture = null;
    }
}
