package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/** What's on the player's own phone right now, for the one in their hand that's seen from outside. It's only drawn while somebody looks at that. */
final class Mirror {
    /** Milliseconds between two pictures. */
    private static final int PACE = 33;

    /** The game wants everything on a model to be a texture that it knows by name. */
    private static final class Picture extends AbstractTexture {
        private void set(GpuTextureView view) {
            glTextureView = view;
            glTexture = view.texture();
        }

        /** Whoever drew it puts it away. */
        @Override
        public void close() {
        }
    }

    private final Phone phone;
    private final Frost frost = new Frost();
    private final Picture[] pictures = new Picture[3];
    private final RenderLayer[] layers = new RenderLayer[3];
    private long wanted = -1000, taken = -1000;

    Mirror(Phone phone) {
        this.phone = phone;
    }

    /** @param step 0 up close, or 1 or 2 for smaller ones */
    @Nullable RenderLayer layer(int step) {
        wanted = Util.getMeasuringTimeMs();
        if (!frost.ready()) return null;
        if (pictures[step] == null) {
            pictures[step] = new Picture();
            var id = OPhone.id("screen_" + step);
            MinecraftClient.getInstance().getTextureManager().registerTexture(id, pictures[step]);
            layers[step] = HeldPhone.layer("screen_" + step, id);
        }
        pictures[step].set(frost.step(step));
        return layers[step];
    }

    /** With every picture of the game, right after the phone itself. */
    void look() {
        long now = Util.getMeasuringTimeMs();
        if (now - wanted > 250 || now - taken < PACE) return;
        taken = now;
        frost.take("screen", 0, phone::glass);
    }

    /** Without anything else on the screen, nobody would call the one above. */
    void tick() {
        if (Util.getMeasuringTimeMs() - taken > 100) look();
    }
}
