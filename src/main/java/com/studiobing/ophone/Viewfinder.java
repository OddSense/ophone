package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.far.Bit;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.util.List;
import java.util.function.Consumer;

/**
 * What the camera app sees. The game has drawn the world by the time the phone is drawn, and nothing on top of it yet, so with the phone held up it's a
 * copy of that. Zooming makes the game itself look closer, like a spyglass does, so nothing gets blurry, and half as far shows more than the player sees.
 * In the hand, the player has to see where they're going, so there it's cut out of the middle, and a selfie is filmed once more by a lens of its own.
 */
final class Viewfinder {
    static final float CLOSEST = 15, WIDEST = 0.5F, SELFIE = 4;

    private final Phone phone;
    /** What was chosen, where it is on its way there, how close the game itself should look, and how close it did when it drew what's there now. */
    private float wanted = 1, zoom = 1, optic = 1, used = 1;
    private @Nullable GpuTexture copy;
    private @Nullable GpuTextureView copyView;
    private final Scenery scenery = new Scenery();
    private @Nullable Lens lens;
    private boolean lensed, front;
    /** From -1 to 1, for photos that should be darker or brighter. */
    float light;

    Viewfinder(Phone phone) {
        this.phone = phone;
    }

    float zoom() {
        return wanted;
    }

    /** What it looks like right now. */
    float shown() {
        return zoom;
    }

    /** @param selfie whether it's the camera on the front, which can't do as much */
    void zoom(float to, boolean selfie) {
        wanted = Math.clamp(to, selfie ? 1 : WIDEST, selfie ? SELFIE : CLOSEST);
    }

    void reset() {
        wanted = 1;
        light = 0;
    }

    /** The game asks how much closer it should look, right before it draws the world. */
    float optic(boolean on) {
        used = on ? optic : 1;
        return used;
    }

    /** Looks at the world again, which has just been drawn. */
    void look(boolean selfie, float seconds) {
        boolean up = phone.up();
        zoom = (float) Math.exp(Phone.toward((float) Math.log(zoom), (float) Math.log(wanted), seconds * 13));
        if (Math.abs(zoom - wanted) < 0.004F * wanted) zoom = wanted;
        front = selfie;
        lensed = selfie && !up && MinecraftClient.getInstance().player != null;
        if (lensed) {
            if (lens == null) lens = new Lens(scenery);
            lens.film(MinecraftClient.getInstance().player, true, 648, 1152);
        } else copy();
        crop = lensed ? zoom : Math.max(1, zoom / used);
        optic = up ? zoom : 1;
    }

    /** How much is cut off around the middle. */
    private float crop = 1;

    float crop() {
        return crop;
    }

    private void copy() {
        var window = MinecraftClient.getInstance().getFramebuffer();
        GpuTexture from = window.getColorAttachment();
        if (from == null) return;
        int width = window.textureWidth, height = window.textureHeight;
        var device = RenderSystem.getDevice();
        if (copy == null || copy.getWidth(0) != width || copy.getHeight(0) != height || copy.getFormat() != from.getFormat()) {
            forget();
            copy = device.createTexture("oPhone camera", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, from.getFormat(), width, height, 1, 1);
            copyView = device.createTextureView(copy);
        }
        // All of it, because the game stretches what it copies from anywhere but the corner.
        device.createCommandEncoder().copyTextureToTexture(from, copy, 0, 0, 0, 0, 0, width, height);
    }

    /** Who can be seen in as much of it as a photo or a video of this shape keeps. */
    List<Bit.Tag> players(float shape) {
        GpuTexture picture = lens == null ? null : lens.picture();
        Sight sight = !lensed ? phone.beam.sight() : picture == null ? null : new Sight(lens.eye, lens.turned, lens.through, (float) picture.getWidth(0) / picture.getHeight(0));
        return sight == null ? List.of() : sight.players(crop, shape, front);
    }

    /** Brings all of what it sees right now to whoever wants to keep it. */
    void take(Consumer<NativeImage> to) {
        GpuTexture picture = lensed && lens != null ? lens.picture() : null;
        if (picture == null) {
            ScreenshotRecorder.takeScreenshot(MinecraftClient.getInstance().getFramebuffer(), to);
            return;
        }
        int width = picture.getWidth(0), height = picture.getHeight(0), row = width * 4;
        var device = RenderSystem.getDevice();
        GpuBuffer buffer = device.createBuffer(() -> "oPhone selfie", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, row * height);
        device.createCommandEncoder().copyTextureToBuffer(picture, buffer, 0, () -> {
            NativeImage image = new NativeImage(width, height, false);
            try (buffer; var view = device.createCommandEncoder().mapBuffer(buffer, true, false)) {
                long from = MemoryUtil.memAddress(view.data()), into = image.imageId();
                // The graphics chip starts at the bottom, and nothing in a photo is clear.
                for (int y = 0; y < height; y++) MemoryUtil.memCopy(from + (long) (height - 1 - y) * row, into + (long) y * row, row);
                for (long at = into + 3, end = into + (long) row * height; at < end; at += 4) MemoryUtil.memPutByte(at, (byte) 255);
            }
            to.accept(image);
        }, 0);
    }

    /** Draws as much of it as fits into this place. It's the same part that a photo or a video keeps, and never mirrored, so a selfie's arm is where the hand is. */
    void draw(Canvas c, float x, float y, float width, float height) {
        GpuTextureView view = lensed && lens != null ? lens.view() : copyView;
        GpuTexture picture = lensed && lens != null ? lens.picture() : copy;
        if (view == null || picture == null) return;
        float wide = picture.getWidth(0), high = picture.getHeight(0), shape = width / height, tall = Math.min(high, wide / shape) / crop, u = tall * shape / wide / 2, v = tall / high / 2;
        Paint.Side side = Paint.Side.front(x, y, width, height);
        // The window's picture is upside down.
        c.paint.solid(view, FilterMode.LINEAR, side, 0.5F - u, 0.5F + v, 0.5F + u, 0.5F - v);
        if (light < 0) c.paint.side(side, Math.round(255 * (1 - gain())) << 24);
        // Twice the light is the same picture once more on top of it.
        for (float more = gain() - 1; more > 0.01F; more--) c.paint.add(view, FilterMode.LINEAR, side, 0.5F - u, 0.5F + v, 0.5F + u, 0.5F - v, Math.min(1, more));
    }

    private float gain() {
        return (float) Math.pow(2, light * 1.1F);
    }

    /** Nobody looks through it anymore. */
    void close() {
        forget();
        if (lens != null) lens.away();
        lens = null;
        scenery.forget();
        optic = used = zoom = wanted = 1;
        light = 0;
    }

    private void forget() {
        if (copyView != null) copyView.close();
        if (copy != null) copy.close();
        copy = null;
        copyView = null;
    }
}
