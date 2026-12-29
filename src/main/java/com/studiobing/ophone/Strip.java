package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.texture.NativeImage;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The pictures of one video on their way to the screen. The next few are unpacked ahead of time on other threads, and one of them is on a texture. */
final class Strip implements AutoCloseable {
    /** How many are unpacked before they're needed. */
    static final int AHEAD = 4;
    private static final ExecutorService WORK = Executors.newFixedThreadPool(3, task -> {
        Thread thread = new Thread(task, "oPhone video");
        thread.setDaemon(true);
        return thread;
    });

    private final Reel reel;
    /** What to do with the colors, or null. Every picture is unpacked again after it has changed. */
    private volatile @Nullable Grade grade;
    private int version;
    private final TreeMap<Integer, @Nullable NativeImage> ready = new TreeMap<>();
    private int wanted, ahead, shown = -1, busy;
    private boolean closed;
    private final Slate slate = new Slate();

    Strip(Reel reel) {
        this.reel = reel;
    }

    void grade(@Nullable Grade to) {
        synchronized (ready) {
            Grade now = to == null || to.plain() ? null : to.copy(), before = grade;
            if (now == null ? before == null : before != null && now.same(before)) return;
            grade = now;
            version++;
            clear();
            shown = -1;
        }
    }

    private void clear() {
        for (NativeImage one : ready.values()) if (one != null) one.close();
        ready.clear();
    }

    /** The last one that was asked for, or while that isn't ready, one from close to it. It's the right way up. */
    @Nullable GpuTextureView view() {
        return slate.view();
    }

    /**
     * Wants one of the pictures to be on the texture. Only on the game's own thread.
     *
     * @param ahead how many of the next ones will be wanted soon, or how many of the ones before when it's negative
     * @return whether that's the one
     */
    boolean show(int frame, int ahead) {
        NativeImage next = null;
        synchronized (ready) {
            if (closed) return false;
            wanted = frame;
            this.ahead = ahead;
            int low = Math.min(frame, frame + ahead), high = Math.max(frame, frame + ahead);
            if (frame != shown) {
                // The right one, or while it isn't there, the closest one it's on its way over.
                int best = -1;
                for (Map.Entry<Integer, NativeImage> one : ready.entrySet()) {
                    if (one.getValue() == null) continue;
                    if (best < 0 || Math.abs(one.getKey() - frame) < Math.abs(best - frame)) best = one.getKey();
                }
                if (best >= 0 && (shown < 0 || Math.abs(best - frame) < Math.abs(shown - frame))) {
                    next = ready.remove(best);
                    shown = best;
                }
            }
            for (Iterator<Map.Entry<Integer, NativeImage>> all = ready.entrySet().iterator(); all.hasNext(); ) {
                Map.Entry<Integer, NativeImage> one = all.next();
                if (one.getValue() == null || one.getKey() >= low && one.getKey() <= high && one.getKey() != shown) continue;
                one.getValue().close();
                all.remove();
            }
            while (busy < 2 && missing() >= 0) {
                busy++;
                WORK.execute(this::work);
                if (busy == 1 && ahead == 0) break;
            }
        }
        if (next != null) {
            slate.put(next);
            next.close();
        }
        return shown == frame;
    }

    /** The next one to unpack, or -1. */
    private int missing() {
        int step = ahead < 0 ? -1 : 1;
        for (int i = 0; i <= Math.abs(ahead); i++) {
            int at = wanted + i * step;
            if (at < 0 || at >= reel.count()) break;
            if (at != shown && !ready.containsKey(at)) return at;
        }
        return -1;
    }

    private void work() {
        while (true) {
            int at, now;
            Grade look;
            synchronized (ready) {
                at = closed ? -1 : missing();
                if (at < 0) {
                    busy--;
                    if (closed && busy == 0) reel.close();
                    return;
                }
                ready.put(at, null);
                now = version;
                look = grade;
            }
            NativeImage image = null;
            try {
                image = Jpeg.read(reel.frame(at));
                if (look != null) look.apply(image.imageId(), image.getWidth(), image.getHeight());
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't read a picture of a video", e);
                // Black, or it would be tried again and again.
                image = new NativeImage(reel.width, reel.height, true);
            }
            synchronized (ready) {
                if (closed || now != version || !ready.containsKey(at)) {
                    image.close();
                    if (now == version) ready.remove(at);
                } else ready.put(at, image);
            }
        }
    }

    /** The file is closed too, as soon as nobody's reading in it anymore. */
    @Override
    public void close() {
        synchronized (ready) {
            if (closed) return;
            closed = true;
            clear();
            if (busy == 0) reel.close();
        }
        slate.close();
    }
}
