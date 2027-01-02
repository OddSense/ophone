package com.studiobing.ophone;

import net.minecraft.client.render.RenderLayer;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/** What's on the player's own phone right now, for the one in their hand that's seen from outside. It's only drawn while somebody looks at that. */
final class Mirror implements Lit {
    /** Milliseconds between two pictures. */
    private static final int PACE = 33;

    private final Phone phone;
    private final Screenful screen = new Screenful("screen");
    private long wanted = -1000, taken = -1000;

    Mirror(Phone phone) {
        this.phone = phone;
    }

    @Override
    public @Nullable RenderLayer layer(int step) {
        wanted = Util.getMeasuringTimeMs();
        return screen.layer(step);
    }

    /** With every picture of the game, right after the phone itself. */
    void look() {
        long now = Util.getMeasuringTimeMs();
        if (now - wanted > 250 || now - taken < PACE) return;
        taken = now;
        screen.take(phone::glass);
    }

    /** Without anything else on the screen, nobody would call the one above. */
    void tick() {
        if (Util.getMeasuringTimeMs() - taken > 100) look();
    }
}
