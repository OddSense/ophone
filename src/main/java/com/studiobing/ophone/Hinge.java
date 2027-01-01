package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

/**
 * An iPhone that opens, on its way from one shape to the other. The right half stays where it is, and the left one turns around the hinge between them. From
 * outside it's the half with the outer screen. While it moves, both screens are only pictures: nobody could use them, and the app can already get used to the other one.
 */
final class Hinge {
    /** How long all of the way takes, in milliseconds. */
    private static final int TIME = 520;
    private final Phone phone;
    private final Stills stills = new Stills();
    /** What the outer screen shows on the way. */
    private Stills.@Nullable Still outer;
    private float open, from, goal;
    private long since;
    private boolean moves, held, wants;

    Hinge(Phone phone) {
        this.phone = phone;
    }

    /** How far it's open, from 0 to 1. */
    float open() {
        return open;
    }

    /** Whether it's somewhere in between. */
    boolean moves() {
        return moves;
    }

    /** It's open or closed right away, as nobody sees it. */
    void rest(boolean opened) {
        if (moves) return;
        open = opened ? 1 : 0;
    }

    /** Opens it, or closes it. Also when it's on its way already. */
    void turn() {
        if (!phone.look().handset.folds()) return;
        if (phone.where() == Phone.Where.AWAY) {
            phone.look().opened = !phone.look().opened;
            phone.settings.changed();
            return;
        }
        to(moves ? 1 - goal : phone.look().opened ? 0 : 1);
    }

    private void to(float end) {
        begin();
        from = open;
        goal = end;
        since = Util.getMeasuringTimeMs();
        held = false;
    }

    private void begin() {
        if (moves) return;
        moves = wants = true;
        phone.shade.deck.leave();
        phone.shade.over = Shade.Over.NONE;
        open = goal = phone.look().opened ? 1 : 0;
    }

    // ---------------------------------------------------------------- the finger

    /** Whether that's the edge that it can be opened or closed with. */
    boolean grabs(Vector2f at) {
        if (!phone.look().handset.folds() || phone.sideways() || moves) return false;
        return phone.look().opened ? at.x < Canvas.X : at.x >= Canvas.RIGHT;
    }

    private float start;

    void grab() {
        begin();
        held = true;
        start = open;
    }

    /** @param right how far the finger is from where it began, in the phone's own pixels */
    void drag(float right) {
        // Half of what the edge really does, so it's halfway where the edge is closest to the player.
        if (held) open = Math.clamp(start - right / 200, 0, 1);
    }

    /** @param tap whether it was only pressed, and {@code speed} how fast the finger went to the right */
    void let(boolean tap, float speed) {
        if (!held) return;
        to(tap ? 1 - start : Math.abs(speed) > Pull.FLICK ? speed < 0 ? 1 : 0 : open > 0.5F ? 1 : 0);
    }

    // ---------------------------------------------------------------- once for every picture

    void move() {
        if (!moves) return;
        if (wants) {
            wants = false;
            boolean opened = phone.look().opened;
            // It's closed for a moment that nobody sees, as only then the app is as narrow as it is there.
            phone.look().opened = false;
            phone.fit();
            stills.drop(outer);
            outer = Stills.of(phone::glass, phone.scale());
            phone.look().opened = true;
            phone.fit();
            if (!opened) phone.settings.changed();
        }
        if (held) return;
        float part = Math.min(1, (Util.getMeasuringTimeMs() - since) / (TIME * Math.max(0.3F, Math.abs(goal - from))));
        open = from + (goal - from) * part * part * (3 - 2 * part);
        if (part < 1) return;
        open = goal;
        moves = false;
        stills.drop(outer);
        outer = null;
        if (goal == 0) {
            phone.look().opened = false;
            phone.settings.changed();
        }
        phone.fit();
    }

    /** Between two pictures of the game. */
    void tick() {
        stills.tick();
    }

    /** Where the phone is meanwhile. */
    Pose pose(Pose closed, Pose opened) {
        Handset.Size size = phone.look().handset.size;
        Pose on = closed.unfolded(size.wide(), size.deep() / 2F).to(opened, open);
        // A bit further away on the way, as the half that turns comes so close.
        return new Pose(on.x(), on.y(), on.scale() * (1 - 0.12F * MathHelper.sin(open * MathHelper.PI)), on.yaw(), on.pitch(), on.roll());
    }

    // ---------------------------------------------------------------- what it looks like

    void draw(Canvas c, float light) {
        Paint paint = c.paint;
        Handset what = phone.look().handset;
        Handset.Size small = what.size, large = what.open;
        GpuTextureView inner = stills.live(phone::glass, paint.scale());
        // Not the game's way to get from one to the other, which only knows whole numbers for these.
        float middle = Pose.MIDDLE_X, wide = small.wide() + (large.wide() / 2F - small.wide()) * open, top = small.top() + (large.top() - small.top()) * open, high = small.high() + (large.high() - small.high()) * open;
        float deep = small.deep() / 2F + (large.deep() - small.deep() / 2F) * open, turned = 180 * (1 - open);
        Shell.keys(c, light);
        c.spots.clear();

        float bend = turned > 90 ? small.hinge() : 0.4F;
        Shell.half(paint, middle, top, wide, high, 0, deep, false, bend, light);
        paint.depth(0);
        screen(paint, inner, 0.5F, 1, middle, Canvas.Y, Canvas.WIDTH / 2F, 0, large.round());
        // The other half takes its light away.
        shade(paint, middle, Canvas.Y, Canvas.WIDTH / 2F, 0, large.round(), 0.62F * (1 - open));

        if (turned <= 90) {
            paint.hinge(middle, turned);
            Shell.half(paint, middle - wide, top, wide, high, 0, deep, true, bend, light);
            screen(paint, inner, 0, 0.5F, middle - Canvas.WIDTH / 2F, Canvas.Y, Canvas.WIDTH / 2F, large.near(), 0);
            shade(paint, middle - Canvas.WIDTH / 2F, Canvas.Y, Canvas.WIDTH / 2F, large.near(), 0, 0.5F * turned / 90);
        } else {
            paint.hinge(middle, turned - 180);
            Shell.half(paint, middle, top, wide, high, deep, deep, false, bend, light);
            float left = middle + (Pose.GLASS_X - small.left()) * wide / small.wide(), across = small.glass() * wide / small.wide(), start = top + Pose.GLASS_Y - small.top();
            if (outer != null) screen(paint, outer.view, 0, 1, left, start, across, small.near(), small.round());
            shade(paint, left, start, across, small.near(), small.round(), 0.5F * (180 - turned) / 90);
        }
        paint.depth(0);
        paint.hinge(0, 0);
    }

    private static void screen(Paint paint, GpuTextureView view, float from, float to, float x, float y, float wide, float left, float right) {
        paint.box(x, y, wide, Canvas.HEIGHT, new float[]{left, right, right, left}, Paint.Room.ALL, (px, py) -> 0xFFFFFFFF, null,
            Paint.Picture.on(view, RenderSystem.getSamplerCache().get(FilterMode.LINEAR), x, y, wide, Canvas.HEIGHT, from, 1, to, 0));
    }

    private static void shade(Paint paint, float x, float y, float wide, float left, float right, float much) {
        int color = Math.round(255 * Math.clamp(much, 0, 1)) << 24;
        if (color != 0) paint.box(x, y, wide, Canvas.HEIGHT, new float[]{left, right, right, left}, Paint.Room.ALL, (px, py) -> color, null, null);
    }
}
