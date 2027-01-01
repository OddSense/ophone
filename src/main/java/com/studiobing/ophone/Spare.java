package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

/**
 * What the game gives up for a film that has the whole phone. The world behind it is only drawn a few times a second, and stays as it was in between. So
 * nearly all of the graphics chip is there for the film, and every picture of it is on time.
 */
public class Spare {
    /** The most pictures a second that make sense then. */
    public static final int MOST = 120;
    /** Milliseconds between two pictures of the world, and how many times longer than one of them takes. */
    private static final int LEAST = 120, LONGEST = 500, SHARE = 14;
    private final Phone phone;
    private @Nullable GpuTexture kept;
    private boolean whole, was;
    private long world, last;
    /** How long a picture of the game takes with and without the world, in milliseconds. */
    private float with, without;

    Spare(Phone phone) {
        this.phone = phone;
    }

    /** Whether something to watch or to play has the whole phone. */
    public boolean on() {
        return phone.films();
    }

    /** Right before the world is drawn. @return whether the last picture of it is there again, so it doesn't have to be */
    public boolean skip() {
        if (!on()) {
            forget();
            return false;
        }
        long now = System.nanoTime();
        float took = Math.min((now - last) / 1e6F, 200);
        last = now;
        if (was) with += (took - with) * 0.3F;
        else without += (took - without) * 0.1F;
        float wait = Within.of((with - without) * SHARE, LEAST, LONGEST);
        GpuTexture to = MinecraftClient.getInstance().getFramebuffer().getColorAttachment();
        boolean fits = whole && kept != null && to != null && kept.getWidth(0) == to.getWidth(0) && kept.getHeight(0) == to.getHeight(0);
        if (!fits || (now - world) / 1e6F > wait) {
            world = now;
            was = true;
            return false;
        }
        was = false;
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(kept, to, 0, 0, 0, 0, 0, to.getWidth(0), to.getHeight(0));
        return true;
    }

    /** The world is on the screen, and nothing else yet. */
    public void drawn() {
        if (!on()) return;
        GpuTexture from = MinecraftClient.getInstance().getFramebuffer().getColorAttachment();
        if (from == null) return;
        int width = from.getWidth(0), height = from.getHeight(0);
        if (kept == null || kept.getWidth(0) != width || kept.getHeight(0) != height) {
            forget();
            kept = RenderSystem.getDevice().createTexture("oPhone world", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_TEXTURE_BINDING, from.getFormat(), width, height, 1, 1);
        }
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(from, kept, 0, 0, 0, 0, 0, width, height);
        whole = true;
    }

    private void forget() {
        if (kept != null) kept.close();
        kept = null;
        whole = false;
    }

    /** The game slows down when nobody has touched anything for a minute, and nobody does that during a film. */
    void tick() {
        if (on() || phone.up() && (phone.page() instanceof SitePage && phone.web.loud() || phone.page() instanceof PocketPage)) MinecraftClient.getInstance().getInactivityFpsLimiter().onInput();
    }
}
