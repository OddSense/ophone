package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Turns what's on an easel into a video, picture by picture. The graphics chip hands them over when it's ready, and two threads pack them. When those can't
 * keep up, a picture is left out and the one before stays longer, so the game never waits. For slow motion there are many more pictures, so there's more of
 * everything.
 */
final class FilmRecorder {
    /** How many bytes a second of video may take, so a minute stays below 100 MB. */
    private static final int BUDGET = 1_550_000;
    private static final int LEAST = 42, BEST = 86;
    /** How many can be on their way from the graphics chip, and how many can wait to be packed. */
    private static final int BUFFERS = 3, WAITING = 4, FAST_BUFFERS = 12, FAST_WAITING = 28;
    /** More pictures a second than any screen needs. */
    private static final int USUAL = 30;
    private static final AtomicInteger NAMES = new AtomicInteger();
    /** For all videos, as there's hardly ever more than one at once. */
    private static final ExecutorService WORK = pool(2);

    /** Only there once somebody films in slow motion. */
    private static final class Fast {
        static final ExecutorService WORK = pool(4);
    }

    private static ExecutorService pool(int threads) {
        return Executors.newFixedThreadPool(threads, task -> {
            Thread thread = new Thread(task, "oPhone film " + NAMES.incrementAndGet());
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY + 1);
            return thread;
        });
    }

    private static final ThreadLocal<Jpeg.Press> PRESS = ThreadLocal.withInitial(Jpeg.Press::new);

    /** What it sounded like, which is made at the end. */
    interface Sound {
        /** Not on the game's own thread. */
        void write(Reel.Writer to, int milliseconds) throws IOException;
    }

    final Easel easel;
    final Path file;
    private final Reel.Writer writer;
    private final Deque<GpuBuffer> buffers = new ArrayDeque<>();
    /** Touched by the threads that pack too. */
    private final Deque<ByteBuffer> memory = new ArrayDeque<>();
    private int made, room;
    private volatile int quality = 68;
    private double pace;
    private final boolean fast;
    /** How large one picture should be. */
    private final double budget;
    /** One after the other, whichever is packed first. */
    private CompletableFuture<Void> last = CompletableFuture.completedFuture(null);
    private volatile boolean broken;
    private boolean over;
    private long next;
    private int missed;

    /** @param rate how many pictures a second */
    FilmRecorder(Path file, int width, int height, double rate) throws IOException {
        this.file = file;
        easel = new Easel(width, height);
        writer = new Reel.Writer(file, width, height);
        pace = 1000 / rate;
        fast = rate > USUAL;
        // However often there's one, about as many of them play in a second.
        budget = (double) BUDGET / USUAL * (rate < USUAL ? 2 : 1);
    }

    /** Whether it's time for the next picture. A little early is better than one frame of the game too late. */
    boolean due(long time) {
        if (over || time < next - Math.min(5, pace / 4)) return false;
        next = Math.max(next + Math.round(pace), time + Math.round(pace) / 2);
        return true;
    }

    /** Whether something's wrong with the disk. */
    boolean broken() {
        return broken;
    }

    int missed() {
        return missed;
    }

    /** How many there are, once it's finished. */
    int frames() {
        return writer.frames();
    }

    /** There are so many that every second one is enough from now on, and of those that are there already. */
    void thin() {
        pace *= 2;
        last = last.thenRun(writer::thin);
    }

    /** Whether there's a place for another one right now. For a video that's made and not filmed, nothing may be left out. */
    boolean ready() {
        synchronized (memory) {
            return (!buffers.isEmpty() || made < (fast ? FAST_BUFFERS : BUFFERS)) && (!memory.isEmpty() || room < (fast ? FAST_WAITING : WAITING));
        }
    }

    /**
     * What's on the easel now is the next picture.
     *
     * @param time in milliseconds since the start
     */
    void take(int time) {
        GpuTexture picture = easel.picture();
        if (over || broken || picture == null) return;
        if (!ready()) {
            missed++;
            return;
        }
        int size = easel.width * easel.height * 4;
        GpuBuffer buffer = buffers.poll();
        if (buffer == null) {
            made++;
            buffer = RenderSystem.getDevice().createBuffer(() -> "oPhone film", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, size);
        }
        ByteBuffer pixels;
        synchronized (memory) {
            pixels = memory.poll();
            if (pixels == null) {
                room++;
                pixels = MemoryUtil.memAlloc(size);
            }
        }
        CompletableFuture<byte[]> packed = new CompletableFuture<>();
        last = last.thenCombine(packed, (none, data) -> {
            if (data == null || broken) return null;
            try {
                writer.frame(data, time);
            } catch (IOException e) {
                broken = true;
                OPhone.LOG.warn("oPhone couldn't go on with a video", e);
            }
            return null;
        });
        GpuBuffer from = buffer;
        ByteBuffer to = pixels;
        RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(picture, buffer, 0, () -> copied(from, to, packed), 0);
    }

    private void copied(GpuBuffer from, ByteBuffer to, CompletableFuture<byte[]> packed) {
        boolean fine = true;
        try (var view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(from, true, false)) {
            // The graphics chip starts at the bottom.
            long start = MemoryUtil.memAddress(view.data()), into = MemoryUtil.memAddress0(to);
            int row = easel.width * 4;
            for (int y = 0; y < easel.height; y++) MemoryUtil.memCopy(start + (long) (easel.height - 1 - y) * row, into + (long) y * row, row);
        } catch (RuntimeException e) {
            fine = false;
            OPhone.LOG.warn("oPhone lost a picture of a video", e);
        }
        if (over) from.close();
        else buffers.add(from);
        if (!fine) {
            give(to);
            packed.complete(null);
            return;
        }
        (fast ? Fast.WORK : WORK).execute(() -> {
            byte[] data = null;
            try {
                data = PRESS.get().pack(to, easel.width, easel.height, quality);
                quality = Within.of(quality + (data.length > budget * 1.12 ? -2 : data.length < budget * 0.9 ? 1 : 0), LEAST, BEST);
            } catch (RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't pack a picture of a video", e);
            } finally {
                give(to);
                packed.complete(data);
            }
        });
    }

    private void give(ByteBuffer pixels) {
        synchronized (memory) {
            if (over) {
                MemoryUtil.memFree(pixels);
                room--;
            } else memory.add(pixels);
        }
    }

    /**
     * No more pictures.
     *
     * @param length in milliseconds
     * @param sound  or null for a silent one
     * @param then   gets the file on the game's own thread, or null if there's none
     */
    void finish(int length, @Nullable Sound sound, Consumer<@Nullable Path> then) {
        end();
        last.whenCompleteAsync((none, error) -> {
            Path done = null;
            try (writer) {
                if (writer.frames() > 0) {
                    if (sound != null && !broken) sound.write(writer, length);
                    writer.finish(length);
                    done = file;
                }
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't save a video", e);
            }
            Path saved = done;
            MinecraftClient.getInstance().execute(() -> then.accept(saved));
        }, WORK);
    }

    /** Nobody wants it. */
    void forget() {
        end();
        last.whenCompleteAsync((none, error) -> {
            try {
                writer.close();
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't throw a video away", e);
            }
        }, WORK);
    }

    private void end() {
        over = true;
        easel.close();
        buffers.forEach(GpuBuffer::close);
        buffers.clear();
        synchronized (memory) {
            memory.forEach(MemoryUtil::memFree);
            room -= memory.size();
            memory.clear();
        }
    }
}
