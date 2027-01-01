package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** The last thing every open app has shown, which is what's on its card in the list of open apps. */
final class Stills {
    /** Pixels for each of the phone's: a card is smaller than the glass, so that's as sharp as the app itself. */
    static final int SHARP = 7;
    /** About two megabytes each. Whoever has more open sees the icon on the oldest ones. */
    static final int MOST = 16;

    static final class Still {
        private final int sharp, width = Canvas.WIDTH;
        private final GpuTexture texture;
        final GpuTextureView view;

        private Still(int sharp) {
            this.sharp = sharp;
            texture = Frost.texture(Canvas.WIDTH * sharp, Canvas.HEIGHT * sharp);
            view = RenderSystem.getDevice().createTextureView(texture);
        }
    }

    private final Map<App, Still> all = new LinkedHashMap<>();
    /** What's been drawn may still be on its way to the window, so it's only thrown away after that. */
    private final List<Still> old = new ArrayList<>();
    private @Nullable Still live;

    void take(App app, Consumer<Canvas> drawing) {
        Still still = all.remove(app);
        if (still != null && still.width != Canvas.WIDTH) {
            drop(still);
            still = null;
        }
        if (still == null) still = new Still(SHARP);
        all.put(app, still);
        Frost.still(still.view, SHARP, drawing);
        if (all.size() > MOST) drop(all.remove(all.keySet().iterator().next()));
    }

    /** One that's as sharp as the window, for whoever asks, who has to drop it. */
    static Still of(Consumer<Canvas> drawing, float scale) {
        Still still = new Still(sharp(scale));
        Frost.still(still.view, still.sharp, drawing);
        return still;
    }

    private static int sharp(float scale) {
        return Within.of((int) Math.ceil(scale), SHARP, 2 * SHARP);
    }

    /**
     * What an app shows right now. As a picture all of it ends where a card does, however round that is.
     *
     * @param scale how many pixels one of the phone's has on the way to its full size
     */
    GpuTextureView live(Consumer<Canvas> drawing, float scale) {
        int sharp = sharp(scale);
        if (live == null || live.sharp != sharp || live.width != Canvas.WIDTH) {
            drop(live);
            live = new Still(sharp);
        }
        Frost.still(live.view, sharp, drawing);
        return live.view;
    }

    /** Not one from when the glass was wider or narrower. */
    @Nullable Still of(App app) {
        Still still = all.get(app);
        return still == null || still.width != Canvas.WIDTH ? null : still;
    }

    /** It's somebody else's from here on, who has to drop it. */
    @Nullable Still release(App app) {
        return all.remove(app);
    }

    void drop(@Nullable Still still) {
        if (still != null) old.add(still);
    }

    /** Nobody needs what's shown right now anymore. */
    void forget() {
        drop(live);
        live = null;
    }

    /** Between two pictures of the game. */
    void tick() {
        for (Still still : old) {
            still.view.close();
            still.texture.close();
        }
        old.clear();
    }
}
