package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.util.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/** Something drawn like on a phone's glass, in three sizes, for a model in the world. The game wants everything on those to be a texture that it knows by name. */
final class Screenful implements Lit {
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

    private final String name;
    private final Frost frost = new Frost();
    private final Picture[] pictures = new Picture[3];
    private final RenderLayer[] layers = new RenderLayer[3];

    Screenful(String name) {
        this.name = name;
    }

    /** Draws it, which may only be done outside of the world. */
    void take(Consumer<Canvas> drawing) {
        frost.take(name, 0, drawing);
    }

    @Override
    public @Nullable RenderLayer layer(int step) {
        if (!frost.ready()) return null;
        if (pictures[step] == null) {
            pictures[step] = new Picture();
            Identifier id = OPhone.id(name + "_" + step);
            MinecraftClient.getInstance().getTextureManager().registerTexture(id, pictures[step]);
            layers[step] = HeldPhone.layer(name + "_" + step, id);
        }
        pictures[step].set(frost.step(step));
        return layers[step];
    }

    /** What was on it is nothing to be seen anymore, until something else is. */
    void clear() {
        frost.forget();
    }
}
