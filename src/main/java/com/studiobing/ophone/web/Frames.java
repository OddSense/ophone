package com.studiobing.ophone.web;

import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** The newest picture of a website on its way to the screen. Older ones that nobody got to see are dropped. */
public final class Frames {
    public interface Taker {
        void take(ByteBuffer pixels, int width, int height);
    }

    private String packed;
    private Site packedFrom, from;
    private ByteBuffer waiting;
    private int width, height;
    private boolean started;
    private long count, number, shown;

    /** Returns right away, unpacking happens on a thread of its own. */
    synchronized void accept(Site site, String picture) {
        packed = picture;
        packedFrom = site;
        if (!started) {
            started = true;
            // More than one, as a large picture takes longer than there's time between two of a film.
            for (int i = 0; i < Math.clamp(Runtime.getRuntime().availableProcessors() / 2 - 1, 2, 3); i++) Web.thread("oPhone pictures " + (i + 1), this::unpack);
        }
        number++;
        notify();
    }

    private void unpack() {
        while (true) {
            String next;
            Site site;
            long which;
            synchronized (this) {
                while (packed == null) {
                    try {
                        wait();
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                next = packed;
                site = packedFrom;
                which = number;
                packed = null;
            }
            byte[] bytes = Base64.getDecoder().decode(next.getBytes(StandardCharsets.ISO_8859_1));
            ByteBuffer data = MemoryUtil.memAlloc(bytes.length);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                data.put(bytes).flip();
                IntBuffer w = stack.mallocInt(1), h = stack.mallocInt(1), parts = stack.mallocInt(1);
                ByteBuffer pixels = STBImage.stbi_load_from_memory(data, w, h, parts, 4);
                if (pixels != null) put(site, pixels, w.get(0), h.get(0), which);
            } finally {
                MemoryUtil.memFree(data);
            }
        }
    }

    private synchronized void put(Site site, ByteBuffer pixels, int w, int h, long which) {
        // The other one was faster with a newer picture, or the app was closed meanwhile.
        if (which <= shown) {
            STBImage.stbi_image_free(pixels);
            return;
        }
        shown = which;
        if (waiting != null) STBImage.stbi_image_free(waiting);
        waiting = pixels;
        from = site;
        width = w;
        height = h;
        count++;
    }

    /** Hands over the newest picture of a site if there's one that hasn't been taken yet. */
    public synchronized boolean take(Site site, Taker taker) {
        if (waiting == null || from != site) return false;
        try {
            taker.take(waiting, width, height);
        } finally {
            STBImage.stbi_image_free(waiting);
            waiting = null;
        }
        return true;
    }

    /** How many there have been. */
    public synchronized long count() {
        return count;
    }

    synchronized void clear() {
        packed = null;
        shown = number;
        if (waiting != null) STBImage.stbi_image_free(waiting);
        waiting = null;
        count = 0;
    }
}
