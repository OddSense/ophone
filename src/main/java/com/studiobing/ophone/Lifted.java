package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;

/**
 * Somebody or something that the finger takes out of a photo: light runs along its edge, it comes up and goes along with the finger, and once it's let go it's
 * back at its place with a menu. It belongs to one photo and is gone as soon as anything else happens.
 */
final class Lifted implements AutoCloseable {
    private static final float UP = 0.055F;
    /** How long the light takes to go past it, and how long until it does again. */
    private static final int RUN = 950, AGAIN = 2600;
    private final Slate picture = new Slate(), light = new Slate(), shade = new Slate();
    final Choices menu = new Choices();
    private final Runnable send, add;
    private @Nullable Cut cut;
    private boolean closed, held = true, leaves, asked;
    private long since;
    private final Vector2f start = new Vector2f(), off = new Vector2f();
    private float up, strong;

    /** @param which the number of whoever it is in {@link Cutouts} */
    Lifted(Phone phone, Path photo, int which, Vector2f at, Runnable add, Runnable send) {
        this.add = add;
        this.send = send;
        start.set(at);
        phone.photos.cut(photo, which, made -> {
            if (closed || made == null) {
                if (made != null) made.close();
                leaves = true;
                return;
            }
            cut = made;
            since = Util.getMeasuringTimeMs();
            try (NativeImage all = made.picture()) {
                picture.put(all);
            }
            light.put(made.light());
            shade.put(made.shade());
        });
    }

    @Nullable Cut cut() {
        return cut;
    }

    void drag(Vector2f at) {
        if (held) off.set(at).sub(start);
    }

    /** It goes back, and the menu asks what to do with it. */
    void let() {
        held = false;
        if (cut == null) leaves = true;
    }

    void leave() {
        held = false;
        leaves = true;
        menu.close();
    }

    /** Whether nothing of it shows anymore. */
    boolean gone() {
        return leaves && !menu.shows() && (cut == null || strong < 0.02F);
    }

    /** Whether the finger or the menu is still busy with it. */
    boolean busy() {
        return held || menu.isOpen();
    }

    /** @param place where all of the photo is: left, top, width and height */
    void draw(Canvas c, float[] place, float seconds) {
        if (cut == null) return;
        up = Phone.toward(up, held ? 1 : leaves ? 0 : 0.35F, seconds * 13);
        strong = Phone.toward(strong, leaves ? 0 : 1, seconds * (leaves ? 12 : 9));
        if (!held) {
            off.x = Phone.toward(off.x, 0, seconds * 13);
            off.y = Phone.toward(off.y, 0, seconds * 13);
            if (!asked && !leaves && off.length() < 1.5F) {
                asked = true;
                ask(c, place);
            } else if (asked && !menu.isOpen()) leaves = true;
        }
        float[] rect = cut.rect;
        float wide = (rect[2] - rect[0]) * place[2], high = (rect[3] - rect[1]) * place[3], grown = 1 + UP * up;
        float x = place[0] + rect[0] * place[2] + off.x - wide * (grown - 1) / 2, y = place[1] + rect[1] * place[3] + off.y - high * (grown - 1) / 2 - 0.7F * up;
        wide *= grown;
        high *= grown;
        float far = 1.9F * up;
        if (shade.view() != null && up > 0.01F) c.image(shade.view(), FilterMode.LINEAR, x + far * 0.15F, y + far, wide, high, 0, 0, 0, 1, 1, Math.round(125 * Math.min(1, up * 1.3F)) << 24 | 0xFFFFFF);
        // On its way back it's exactly on top of itself, so nobody sees it go.
        int there = Math.round(255 * Math.min(1, strong * 3)) << 24 | 0xFFFFFF;
        if (picture.view() != null) c.image(picture.view(), FilterMode.LINEAR, x, y, wide, high, 0, 0, 0, 1, 1, there);
        if (light.view() != null) light(c, x, y, wide, high);
        menu.draw(c, seconds);
    }

    /** A band of light that runs over its edge from one corner to the other, and a little of it everywhere all the time. */
    private void light(Canvas c, float x, float y, float wide, float high) {
        long time = Util.getMeasuringTimeMs() - since;
        float run = (time % AGAIN) / (float) RUN, at = -0.35F + 1.7F * run, calm = 0.34F * Math.min(1, time / 500F);
        boolean first = time < AGAIN;
        c.lit(light.view(), x, y, wide, high, (px, py) -> {
            float along = ((px - x) / wide * 0.55F + (py - y) / high * 0.45F) - at, band = run > 1.2F ? 0 : (float) Math.exp(-along * along * 26);
            return Math.round(255 * strong * Math.min(1, calm + (first ? 1 : 0.6F) * band)) << 24 | 0xFFFFFF;
        });
    }

    private void ask(Canvas c, float[] place) {
        float[] rect = cut.rect;
        float edge = (float) cut.room / cut.width * (rect[2] - rect[0]), lower = (float) cut.room / cut.height * (rect[3] - rect[1]);
        float middle = place[0] + (rect[0] + rect[2]) / 2 * place[2], top = place[1] + (rect[1] + lower) * place[3] - 2.5F, bottom = place[1] + (rect[3] - lower) * place[3] + 2.5F;
        boolean above = top - 26 > Canvas.TOP + 12;
        // Somebody who's as high as the photo has the menu in front of them.
        float y = above ? top : bottom + 26 < Canvas.BOTTOM - 22 ? bottom : (Canvas.TOP + Canvas.BOTTOM) / 2F;
        menu.open(Within.of(middle, Canvas.X + 6, Canvas.RIGHT - 6), y, above, new Choices.Choice(Canvas.Mark.STICKER, Canvas.say("add_sticker"), add), new Choices.Choice(Canvas.Mark.CHAT, Canvas.say("send_in_messages"), send));
    }

    @Override
    public void close() {
        closed = true;
        menu.close();
        picture.close();
        light.close();
        shade.close();
        if (cut != null) cut.close();
        cut = null;
    }
}
