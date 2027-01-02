package com.studiobing.ophone;

import net.minecraft.client.render.RenderLayer;
import org.jspecify.annotations.Nullable;

/** What's on the screen of a phone in the world. */
interface Lit {
    /** @param step 0 up close, or 1 or 2 for smaller ones. @return null as long as there's nothing to see yet */
    @Nullable RenderLayer layer(int step);
}
