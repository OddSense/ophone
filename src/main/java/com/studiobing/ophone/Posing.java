package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * What the camera only needs for portraits: who it's of, how far away everything is, and what that will look like. Nothing of it is there, or measured, while the
 * camera does something else.
 */
final class Posing implements AutoCloseable {
    final Sitter sitter = new Sitter();
    final LightWheel wheel = new LightWheel();
    final Opening opening = new Opening();
    Portrait.Style style = Portrait.Style.USUAL;
    /** Whether the row for how soft it is shows instead of the lights. */
    boolean opens;
    /** What the game has drawn the world into, which still knows how far away all of it is. Tests bring their own. */
    Supplier<@Nullable GpuTextureView> world = () -> MinecraftClient.getInstance().getFramebuffer().getDepthAttachmentView();
    private @Nullable Gauge gauge;
    private @Nullable Darkroom room;
    private @Nullable GpuTextureView print;
    /** How soft it is already. */
    private float much;
    private boolean measured;

    /** Looks how far away everything is, as long as the game still knows that. */
    void measure(@Nullable GpuTextureView depth, @Nullable Sight sight, Viewfinder finder, boolean selfie, float seconds) {
        if (depth == null || sight == null) return;
        sitter.look(sight, finder.crop(), selfie, finder.zoom(), seconds);
        if (gauge == null) gauge = new Gauge();
        gauge.read(depth, sight, sitter.them(), sitter.others());
        measured = true;
    }

    Sitter.Trouble trouble() {
        return measured ? sitter.trouble(style.light()) : Sitter.Trouble.NOBODY;
    }

    boolean ready() {
        return trouble() == Sitter.Trouble.NONE;
    }

    /** The picture as it will be, or null as long as it's an ordinary one. */
    void develop(Viewfinder finder, float seconds) {
        much = Phone.toward(much, ready() ? 1 : 0, seconds * 9);
        GpuTextureView color = finder.seen(), far = gauge == null ? null : gauge.view();
        Sight sight = finder.sight();
        print = null;
        if (much < 0.02F || color == null || far == null || sight == null) return;
        // While the window gets another size, one is still as large as it was.
        if (color.texture().getWidth(0) != far.texture().getWidth(0) || color.texture().getHeight(0) != far.texture().getHeight(0)) return;
        if (room == null) room = new Darkroom();
        float wide = Math.min(1, Photos.SHAPE / sight.shape()) / finder.crop(), high = Math.min(1, sight.shape() / Photos.SHAPE) / finder.crop();
        print = room.develop(color, far, wide, high, sitter.portrait(style), much);
    }

    @Nullable GpuTextureView print() {
        return print;
    }

    /** How far away everything was when that was measured last, for whoever else wants to know. */
    @Nullable GpuTextureView far() {
        return gauge == null ? null : gauge.view();
    }

    /** Brings the sharp picture and how far away everything in it is, in this order. */
    void take(Viewfinder finder, BiConsumer<NativeImage, NativeImage> to) {
        if (gauge == null) return;
        NativeImage[] both = new NativeImage[2];
        Runnable done = () -> {
            if (both[0] != null && both[1] != null) to.accept(both[0], both[1]);
        };
        finder.take(image -> {
            both[0] = image;
            done.run();
        });
        gauge.take(image -> {
            both[1] = image;
            done.run();
        });
    }

    /** Somebody else could be in front of it now. */
    void forget() {
        sitter.forget();
        much = 0;
        print = null;
        measured = false;
    }

    @Override
    public void close() {
        forget();
        if (gauge != null) gauge.close();
        if (room != null) room.close();
        gauge = null;
        room = null;
    }
}
