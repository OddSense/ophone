package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * What happens right before a photo and right after it, for Live Photos. Nobody knows when somebody will take one, so the last moment is always there while the
 * camera is open for photos: a few small pictures a second, packed by another thread, and only in memory. Nothing's written before there is a photo, so a
 * crash leaves an ordinary one. While it's off, none of this exists. It hears the game like videos do, and never the microphone, which would be open all the
 * time otherwise.
 */
final class LiveTape implements AutoCloseable {
    static final int WIDTH = 480, HEIGHT = 640, RATE = 15;
    /** How much there is before a photo and after it, in milliseconds. */
    static final int AROUND = 1500;
    private static final int PACE = 1000 / RATE, QUALITY = 74, BUFFERS = 3, WAITING = 3;
    /** With less than that it doesn't look like anything moves. */
    private static final int LEAST = 4;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone live");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        return thread;
    });
    private static final ThreadLocal<Jpeg.Press> PRESS = ThreadLocal.withInitial(Jpeg.Press::new);

    /** One picture and when it was. It's null inside if it got lost on the way. */
    private record Frame(long time, CompletableFuture<byte @Nullable []> data) {
    }

    /** What belongs to one photo. Several of them that were taken quickly have some of the same pictures. */
    private static final class Shot {
        final long time = Util.getMeasuringTimeMs();
        final List<Frame> frames = new ArrayList<>();
        final CompletableFuture<Path> photo = new CompletableFuture<>();
    }

    private final Phone phone;
    private final Deque<Frame> last = new ArrayDeque<>();
    private final List<Shot> shots = new ArrayList<>();
    private final Deque<GpuBuffer> buffers = new ArrayDeque<>();
    /** Touched by the thread that packs too. */
    private final Deque<ByteBuffer> memory = new ArrayDeque<>();
    private int made, room;
    private @Nullable Easel easel;
    private Hearing.@Nullable Take sound;
    private long since, next, cleaned;
    /** Counts up each time it's put away, as some pictures could still be on their way then. */
    private int round;

    LiveTape(Phone phone) {
        this.phone = phone;
    }

    /** Whether it's still filming what comes after a photo. */
    boolean taking() {
        return !shots.isEmpty();
    }

    /** What the camera sees now, if it's time for that. */
    void see(Viewfinder finder) {
        long now = Util.getMeasuringTimeMs();
        if (sound == null) {
            since = cleaned = now;
            sound = phone.films.ears.listen(now);
        }
        tick();
        if (now < next - 5) return;
        next = Math.max(next + PACE, now + PACE / 2);
        if (!ready()) return;
        if (easel == null) easel = new Easel(WIDTH, HEIGHT);
        easel.draw(c -> finder.draw(c, Canvas.X, Canvas.Y, Canvas.WIDTH, Easel.high(WIDTH, HEIGHT)));
        Frame frame = new Frame(now, new CompletableFuture<>());
        last.add(frame);
        for (Shot one : shots) one.frames.add(frame);
        while (!last.isEmpty() && last.getFirst().time < now - AROUND) last.removeFirst();
        take(easel.picture(), frame.data);
        if (now - cleaned < 1000) return;
        cleaned = now;
        // Whatever could be heard before that isn't in any photo anymore.
        long from = shots.isEmpty() ? now : shots.getFirst().time;
        sound.forget(from - AROUND - 200);
    }

    private boolean ready() {
        synchronized (memory) {
            return (!buffers.isEmpty() || made < BUFFERS) && (!memory.isEmpty() || room < WAITING);
        }
    }

    /**
     * A photo is taken right now.
     *
     * @return wants to know where it is once it's saved
     */
    Consumer<Path> shoot() {
        if (sound == null) return photo -> {
        };
        Shot shot = new Shot();
        for (Frame one : last) if (one.time >= shot.time - AROUND) shot.frames.add(one);
        shots.add(shot);
        return shot.photo::complete;
    }

    void tick() {
        long now = Util.getMeasuringTimeMs();
        while (!shots.isEmpty() && now - shots.getFirst().time >= AROUND) end(shots.removeFirst(), now);
    }

    /** The camera looks at something else now, so that's where it ends. */
    void cut() {
        long now = Util.getMeasuringTimeMs();
        while (!shots.isEmpty()) end(shots.removeFirst(), now);
        last.clear();
    }

    private void end(Shot shot, long now) {
        if (shot.frames.size() < LEAST || sound == null) return;
        long first = shot.frames.getFirst().time, over = Math.min(now, shot.time + AROUND);
        int length = (int) Math.max(over - first, shot.frames.getLast().time - first + PACE);
        Supplier<short[]> heard = sound.part((first - since) * Reel.RATE / 1000, (int) ((long) length * Reel.RATE / 1000));
        CompletableFuture<?>[] all = shot.frames.stream().map(Frame::data).toArray(CompletableFuture[]::new);
        CompletableFuture.allOf(all).thenCombine(shot.photo, (none, photo) -> photo).thenAccept(photo -> {
            List<byte[]> pictures = new ArrayList<>();
            List<Integer> times = new ArrayList<>();
            for (Frame one : shot.frames) {
                byte[] data = one.data.join();
                if (data == null) continue;
                pictures.add(data);
                times.add((int) (one.time - first));
            }
            if (pictures.size() >= LEAST) phone.photos.live(photo, new LiveFilm(pictures, times, length, (int) (shot.time - first), heard));
        });
    }

    private void take(@Nullable GpuTexture picture, CompletableFuture<byte @Nullable []> to) {
        if (picture == null) {
            to.complete(null);
            return;
        }
        int size = WIDTH * HEIGHT * 4, now = round;
        GpuBuffer buffer = buffers.poll();
        if (buffer == null) {
            made++;
            buffer = RenderSystem.getDevice().createBuffer(() -> "oPhone live", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, size);
        }
        ByteBuffer pixels;
        synchronized (memory) {
            pixels = memory.poll();
            if (pixels == null) {
                room++;
                pixels = MemoryUtil.memAlloc(size);
            }
        }
        GpuBuffer from = buffer;
        ByteBuffer into = pixels;
        RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(picture, buffer, 0, () -> copied(from, into, to, now), 0);
    }

    private void copied(GpuBuffer from, ByteBuffer to, CompletableFuture<byte @Nullable []> packed, int then) {
        boolean fine = true;
        try (var view = RenderSystem.getDevice().createCommandEncoder().mapBuffer(from, true, false)) {
            MemoryUtil.memCopy(MemoryUtil.memAddress(view.data()), MemoryUtil.memAddress0(to), (long) WIDTH * HEIGHT * 4);
        } catch (RuntimeException e) {
            fine = false;
            OPhone.LOG.warn("oPhone lost a picture of a Live Photo", e);
        }
        if (then != round) from.close();
        else buffers.add(from);
        if (!fine) {
            give(to, then);
            packed.complete(null);
            return;
        }
        WORK.execute(() -> {
            byte[] data = null;
            try {
                upright(to);
                data = PRESS.get().pack(to, WIDTH, HEIGHT, QUALITY);
            } catch (RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't pack a picture of a Live Photo", e);
            } finally {
                give(to, then);
                packed.complete(data);
            }
        });
    }

    /** The graphics chip starts at the bottom. */
    private static void upright(ByteBuffer pixels) {
        int row = WIDTH * 4;
        long start = MemoryUtil.memAddress0(pixels), spare = MemoryUtil.nmemAlloc(row);
        for (int y = 0; y < HEIGHT / 2; y++) {
            long above = start + (long) y * row, below = start + (long) (HEIGHT - 1 - y) * row;
            MemoryUtil.memCopy(above, spare, row);
            MemoryUtil.memCopy(below, above, row);
            MemoryUtil.memCopy(spare, below, row);
        }
        MemoryUtil.nmemFree(spare);
    }

    private void give(ByteBuffer pixels, int then) {
        synchronized (memory) {
            if (then != round) MemoryUtil.memFree(pixels);
            else memory.add(pixels);
        }
    }

    /** Nothing's left of it, as if it had never been on. */
    @Override
    public void close() {
        cut();
        if (sound != null) sound.end();
        sound = null;
        if (easel != null) easel.close();
        easel = null;
        next = 0;
        buffers.forEach(GpuBuffer::close);
        buffers.clear();
        synchronized (memory) {
            round++;
            memory.forEach(MemoryUtil::memFree);
            memory.clear();
            made = room = 0;
        }
    }

    /** Whether there's anything of it in memory. */
    boolean rests() {
        return sound == null && easel == null && last.isEmpty() && shots.isEmpty();
    }
}
