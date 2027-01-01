package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.file.Path;

/**
 * Pictures of the phone's own screen. Both mouse buttons at once take one, like the two keys on the sides of a real phone. The screen flashes, and what was on
 * it waits as a small picture in the corner for a moment: a press opens it, and a push to the left sends it away.
 */
final class Snaps {
    /** How many pixels each of the phone's has: as sharp as the glass is on the real one, or nearly. A wide one has enough of them with less. */
    private static int sharp() {
        return Canvas.WIDTH > 200 ? 12 : 15;
    }

    private static final int FLASH = 420, LANDS = 420, STAYS = 5000, LEAVES = 220;
    private static final float TALL = 17 * 156 / 72F, LEFT = Canvas.X + 4, TOP = Canvas.BOTTOM - 5 - TALL;

    private final Phone phone;
    private boolean wanted;
    /** What's in the corner, since when, and where it's saved as soon as it is. */
    private @Nullable Easel easel;
    private long since = -FLASH, gone;
    private float pushed;
    private boolean held, opens;
    private @Nullable Path file;

    Snaps(Phone phone) {
        this.phone = phone;
    }

    void take() {
        wanted = !phone.battery.dead();
    }

    /** After the phone has been drawn, as nothing else can be drawn in the middle of that. */
    void drawn() {
        if (!wanted) return;
        wanted = false;
        close();
        Easel now = new Easel(Canvas.WIDTH * sharp(), Canvas.HEIGHT * sharp());
        try {
            now.draw(phone::glass);
            keep(now);
        } catch (RuntimeException e) {
            OPhone.LOG.warn("oPhone couldn't take a picture of its screen", e);
            now.close();
            return;
        }
        easel = now;
        since = Util.getMeasuringTimeMs();
        gone = 0;
        pushed = 0;
        held = opens = false;
        file = null;
        Notices.sound(SoundEvents.ITEM_SPYGLASS_USE, 1.4F, 1);
        Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1.8F, 0.5F);
    }

    private void keep(Easel now) {
        int wide = now.width, high = now.height;
        Facts.Fact fact = Facts.here(false, 1);
        fact.screen = true;
        var device = RenderSystem.getDevice();
        GpuBuffer buffer = device.createBuffer(() -> "oPhone screenshot", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, wide * high * 4);
        device.createCommandEncoder().copyTextureToBuffer(now.picture(), buffer, 0, () -> {
            NativeImage image = new NativeImage(wide, high, false);
            try (buffer; var view = device.createCommandEncoder().mapBuffer(buffer, true, false)) {
                ByteBuffer data = view.data();
                long from = MemoryUtil.memAddress(data);
                int row = wide * 4;
                // The graphics chip starts at the bottom.
                for (int y = 0; y < high; y++) MemoryUtil.memCopy(from + (long) (high - 1 - y) * row, image.imageId() + (long) y * row, row);
            }
            phone.photos.keep(image, fact, saved -> {
                if (easel != now) return;
                file = saved;
                if (opens) open();
            });
        }, 0);
    }

    // ---------------------------------------------------------------- the small one

    private boolean shows() {
        return easel != null && Util.getMeasuringTimeMs() - since > LANDS && gone == 0;
    }

    /** How wide the small one is. */
    private float small() {
        return easel == null ? 0 : TALL * easel.width / easel.height;
    }

    boolean has(float x, float y) {
        return shows() && !phone.sideways() && x > LEFT - 2 && x < LEFT + small() + 2 && y > TOP - 2 && y < TOP + TALL + 2;
    }

    /** @param by how far to the right the finger is from where it started */
    void push(float by) {
        held = true;
        pushed = Math.min(0, by);
    }

    /** @param tap whether the finger never went anywhere */
    void let(boolean tap) {
        held = false;
        if (tap) open();
        else if (pushed < -5) gone = Util.getMeasuringTimeMs();
        else pushed = 0;
    }

    /** It could still be on its way to the disk. */
    private void open() {
        if (file == null) {
            opens = true;
            return;
        }
        Path saved = file;
        close();
        if (phone.locked()) phone.unlock();
        phone.photo(saved);
    }

    /** The phone goes away, or another one comes. */
    void close() {
        if (easel != null) easel.close();
        easel = null;
    }

    void draw(Canvas c, boolean wide) {
        long now = Util.getMeasuringTimeMs(), age = now - since;
        // Neither is something that's really on the screen.
        if (phone.again || easel == null) return;
        if (gone == 0 && !held && age > STAYS) gone = now;
        if (gone != 0 && now - gone > LEAVES) {
            close();
            return;
        }
        if (!wide && easel.view() != null) {
            float part = Math.clamp((float) age / LANDS, 0, 1), left = 1 - part;
            part = 1 - left * left * left;
            float small = small(), x = Canvas.X + (LEFT - Canvas.X) * part, y = Canvas.Y + (TOP - Canvas.Y) * part, across = Canvas.WIDTH + (small - Canvas.WIDTH) * part, high = across * easel.height / easel.width, round = Canvas.ROUND + (2.2F - Canvas.ROUND) * part;
            x += pushed;
            if (gone != 0) x -= (small + 12) * (float) Math.pow((now - gone) / (float) LEAVES, 1.6);
            float edge = 0.7F * part;
            c.cover();
            for (int i = 3; i > 0; i--) c.box(x - edge - i * 0.7F, y - edge - i * 0.7F + 0.6F, across + 2 * edge + i * 1.4F, high + 2 * edge + i * 1.4F, round + edge + i * 0.7F, Math.round(26 * part) << 24);
            c.box(x - edge, y - edge, across + 2 * edge, high + 2 * edge, round + edge, Canvas.WHITE);
            c.image(easel.view(), FilterMode.LINEAR, x, y, across, high, round, 0, 1, 1, 0);
        }
        if (age < FLASH) c.box(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.ROUND, Math.round(235 * (float) Math.pow(1 - age / (float) FLASH, 1.5)) << 24 | 0xFFFFFF);
    }
}
