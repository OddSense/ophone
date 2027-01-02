package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What's on the screens of the phones in the hands of others: a home screen with their wallpaper, cut out the way their phone is. What they really do on it
 * is theirs alone, so it's always the first page as it is on a new phone. Two players with the same phone and the same wallpaper share one picture.
 */
final class Facades {
    /** How many of them stay, and how long one counts as being looked at, in milliseconds. */
    private static final int MOST = 12, LOOKED = 1500;

    /** One kind of phone with one wallpaper. */
    private record What(Object wallpaper, Handset phone, boolean open) {
    }

    private static final class One implements Lit {
        final Screenful screen;
        @Nullable What what;
        long wanted = -LOOKED;
        int minute = -1;

        One(String name) {
            screen = new Screenful(name);
        }

        @Override
        public @Nullable RenderLayer layer(int step) {
            return screen.layer(step);
        }
    }

    private final Phone phone;
    private final List<One> all = new ArrayList<>();
    private long looked;

    Facades(Phone phone) {
        this.phone = phone;
    }

    /** What's on somebody's phone. Nothing is drawn here, as that isn't possible in the middle of the world. */
    @Nullable Lit of(UUID who, Wear wear, float open) {
        Backdrops.Theirs theirs = phone.backdrops.of(who);
        What what = new What(theirs.word != null ? theirs.word : theirs, wear.what(), wear.what().folds() && open >= 0.5F);
        long now = Util.getMeasuringTimeMs();
        One oldest = null;
        for (One one : all) {
            if (what.equals(one.what)) {
                one.wanted = now;
                return one;
            }
            if (oldest == null || one.wanted < oldest.wanted) oldest = one;
        }
        if (all.size() < MOST) all.add(oldest = new One("facade_" + all.size()));
        else if (now - oldest.wanted < LOOKED) return null;
        oldest.screen.clear();
        oldest.what = what;
        oldest.minute = -1;
        oldest.wanted = now;
        return oldest;
    }

    /** With every picture of the game, when the world is done. Only one of them at a time, and again whenever the clock on it changes. */
    void look() {
        long now = looked = Util.getMeasuringTimeMs();
        LocalDateTime time = LocalDateTime.now();
        int minute = time.getHour() * 60 + time.getMinute();
        for (One one : all) {
            if (one.what == null || now - one.wanted > LOOKED || one.minute == minute || !ready(one.what)) continue;
            one.minute = minute;
            draw(one);
            return;
        }
    }

    /** Without anything else on the screen, nobody would call the one above. */
    void tick() {
        if (Util.getMeasuringTimeMs() - looked > 100) look();
    }

    private void draw(One one) {
        What what = one.what;
        Handset.Size size = what.phone.size(what.open);
        Canvas.narrow(size.glass(), size.round(), size.near(), () -> one.screen.take(c -> draw(c, phone, what)));
        // Where everything is on the player's own phone is worked out from its glass.
        Home.measure(phone.look().large);
    }

    private boolean ready(What what) {
        if (what.wallpaper instanceof Backdrops.Theirs photo) return photo.there();
        String word = (String) what.wallpaper;
        return !word.startsWith(Wallpaper.ART) || Walls.small(word.substring(Wallpaper.ART.length())) != null;
    }

    private void draw(Canvas c, Phone phone, What what) {
        boolean light = false;
        if (what.wallpaper instanceof Backdrops.Theirs theirs) {
            fill(c, theirs.view());
        } else {
            String word = (String) what.wallpaper;
            light = Wallpaper.light(word);
            if (word.startsWith(Wallpaper.ART)) fill(c, Walls.small(word.substring(Wallpaper.ART.length())));
            else Wallpaper.draw(c, phone, word, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Canvas.WHITE);
        }
        Home.fresh(c, phone, light);
        status(c, what.phone, what.phone.front(what.open), light ? 0xFF1C1C1E : Canvas.WHITE);
    }

    /** The middle of it on all of the glass. */
    private static void fill(Canvas c, GpuTextureView view) {
        float shape = (float) view.getWidth(0) / view.getHeight(0), room = (float) Canvas.WIDTH / Canvas.HEIGHT, u = Math.min(1, room / shape) / 2, v = Math.min(1, shape / room) / 2;
        c.image(view, FilterMode.LINEAR, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0.5F - u, 0.5F - v, 0.5F + u, 0.5F + v);
    }

    /** The clock, the signal and the battery where that phone has them, see {@link Shade}. Nobody else knows how full it really is. */
    private static void status(Canvas c, Handset what, Handset.Front front, int color) {
        String time = Canvas.TIME.format(LocalDateTime.now());
        switch (front) {
            case ISLAND -> {
                float y = Canvas.Y + 4.5F, x = Canvas.RIGHT - 11.7F;
                c.bold(time, Canvas.X + 6.2F, y - 0.15F, 0.43F, color);
                battery(c, x, y, color);
                c.mark(Canvas.Mark.WIFI, x - 4.3F, y - 0.35F, 3.5F, color);
                Shade.bars(c, x - 8.9F, y + 0.1F, 4, color);
                c.box(Canvas.MIDDLE - Island.SMALL / 2, Canvas.Y + Island.UP, Island.SMALL, Island.HIGH, Island.HIGH / 2, Canvas.BLACK);
                Island.lens(c, Canvas.Y + Island.UP + Island.HIGH / 2, 1);
            }
            case NOTCH -> {
                // The notch itself is a part of the model.
                float ear = (Canvas.WIDTH - Bezel.notch(what)) / 2F, small = Math.min(1, ear / 20), y = Canvas.Y + 4.4F, x = Canvas.RIGHT - ear * 0.46F, size = 0.43F * Math.max(0.88F, small);
                c.bold(time, Canvas.X + ear * 0.54F - c.boldWidth(time) * size / 2, y - size * 3.6F, size, color);
                c.larger(x, y, small, () -> {
                    battery(c, x + 1.6F, y - 1.45F, color);
                    c.mark(Canvas.Mark.WIFI, x - 2.7F, y - 1.8F, 3.5F, color);
                    Shade.bars(c, x - 7.3F, y - 1.35F, 4, color);
                });
            }
            case BUTTON -> {
                float y = Canvas.Y + 4.3F, x = Canvas.X + 2.4F;
                Shade.bars(c, x, y - 1.35F, 4, color);
                c.mark(Canvas.Mark.WIFI, x + 5.2F, y - 1.8F, 3.5F, color);
                c.boldCentered(time, Canvas.MIDDLE, y - 0.41F * 3.6F, 0.41F, color);
                battery(c, Canvas.RIGHT - 9, y - 1.45F, color);
            }
            case HOLE, NOTHING -> {
                boolean out = front == Handset.Front.HOLE;
                float x = Canvas.RIGHT - Bezel.HOLE_X, y = Canvas.Y + (out ? 22.6F : 7), round = 4.6F, wide = round * 0.2F;
                c.boldCentered(time, x, y - 1.45F, 0.4F, color);
                c.arc(x, y + 9, round - wide / 2, wide, -0.36F, 0.36F, color, color);
                c.mark(Canvas.Mark.WIFI, x - round * 0.48F, y + 9 - round * 0.54F, round * 0.96F, color);
                if (out) Bezel.hole(c);
            }
        }
    }

    private static void battery(Canvas c, float x, float y, int color) {
        c.box(x, y, 5.7F, 2.9F, 1, color);
        c.box(x + 6, y + 0.9F, 0.45F, 1.1F, 0.22F, color);
    }
}
