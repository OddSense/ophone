package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.VertexSorter;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BlockRenderLayer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.chunk.BlockBufferAllocatorStorage;
import net.minecraft.client.render.chunk.ChunkRendererRegion;
import net.minecraft.client.render.chunk.ChunkRendererRegionBuilder;
import net.minecraft.client.render.chunk.SectionBuilder;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Util;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.ChunkStatus;
import org.joml.FrustumIntersection;
import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The blocks around a phone's camera. The game's own way of drawing the world is only made for one view, and other mods replace all of it, so these are
 * built apart from that, from the same models, in the background.
 */
final class Scenery {
    /** How far there's anything to see, in blocks and in sections of 16. */
    static final float FAR = 52;
    private static final int KEPT = 500, AT_ONCE = 2;
    private final float reach;
    private final int around;
    /** After how long a section could look different, and is made again, in milliseconds. */
    private static final int AGAIN = 6000;

    /** What's drawn with one kind of drawing. */
    record Part(GpuBuffer corners, int count) {
    }

    static final class Section {
        final int x, y, z;
        final Map<BlockRenderLayer, Part> parts = new EnumMap<>(BlockRenderLayer.class);
        List<BlockEntity> things = List.of();
        private long made, used;
        private boolean busy, known, old;

        private Section(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        private void forget() {
            for (Part part : parts.values()) part.corners.close();
            parts.clear();
        }
    }

    private record Built(int round, Section section, Map<BlockRenderLayer, ByteBuffer> corners, List<BlockEntity> things) {
    }

    private final Map<Long, Section> sections = new HashMap<>();
    private final ConcurrentLinkedQueue<Built> built = new ConcurrentLinkedQueue<>();
    private final ExecutorService work = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone camera");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private @Nullable ClientWorld world;
    private @Nullable BlockBufferAllocatorStorage memory;
    private int round, busy;

    Scenery() {
        this(FAR, 4);
    }

    /** @param reach how far it's looked at, in blocks, which is so many sections in each direction */
    Scenery(float reach, int around) {
        this.reach = reach;
        this.around = around;
    }

    /** A block there isn't what it was, so this section can't wait. What's right next to another one can be seen in there too. */
    void changed(int x, int y, int z) {
        for (int i = 0; i < 27; i++) {
            Section one = sections.get(ChunkSectionPos.asLong(x + i % 3 - 1 >> 4, y + i / 3 % 3 - 1 >> 4, z + i / 9 - 1 >> 4));
            if (one != null) one.old = true;
        }
    }

    /** Everything that can be seen from there, the closest first. What's missing comes with one of the next pictures. */
    List<Section> seen(ClientWorld world, Vec3d eye, FrustumIntersection sight) {
        if (world != this.world) {
            forget();
            this.world = world;
        }
        take();
        long now = Util.getMeasuringTimeMs();
        int cx = ChunkSectionPos.getSectionCoord(eye.x), cy = ChunkSectionPos.getSectionCoord(eye.y), cz = ChunkSectionPos.getSectionCoord(eye.z);
        List<Section> all = new ArrayList<>(), wanted = new ArrayList<>();
        Map<Section, Double> far = new HashMap<>();
        for (int x = cx - around; x <= cx + around; x++) {
            for (int z = cz - around; z <= cz + around; z++) {
                var chunk = world.getChunkManager().getChunk(x, z, ChunkStatus.FULL, false);
                if (chunk == null) continue;
                for (int y = Math.max(cy - around, world.getBottomSectionCoord()); y <= Math.min(cy + around, world.getTopSectionCoord()); y++) {
                    if (chunk.getSection(world.sectionCoordToIndex(y)).isEmpty()) continue;
                    float left = (float) (x * 16 - eye.x), low = (float) (y * 16 - eye.y), front = (float) (z * 16 - eye.z);
                    float dx = Math.max(0, Math.max(left, -left - 16)), dy = Math.max(0, Math.max(low, -low - 16)), dz = Math.max(0, Math.max(front, -front - 16));
                    double away = dx * dx + dy * dy + dz * dz;
                    if (away > reach * reach || !sight.testAab(left, low, front, left + 16, low + 16, front + 16)) continue;
                    int sx = x, sy = y, sz = z;
                    Section section = sections.computeIfAbsent(ChunkSectionPos.asLong(x, y, z), key -> new Section(sx, sy, sz));
                    section.used = now;
                    far.put(section, away);
                    if (section.known) all.add(section);
                    if (!section.busy && (!section.known || section.old || now - section.made > AGAIN)) wanted.add(section);
                }
            }
        }
        all.sort(java.util.Comparator.comparing(far::get));
        // New ones first. The ones that are only made again can wait.
        wanted.sort(java.util.Comparator.<Section, Boolean>comparing(one -> one.known && !one.old).thenComparing(far::get));
        var regions = new ChunkRendererRegionBuilder();
        for (Section section : wanted) {
            if (busy >= AT_ONCE) break;
            build(world, section, regions);
        }
        if (sections.size() > KEPT) sections.values().removeIf(one -> {
            if (one.busy || now - one.used < 10_000) return false;
            one.forget();
            return true;
        });
        return all;
    }

    private void build(ClientWorld world, Section section, ChunkRendererRegionBuilder regions) {
        long key = ChunkSectionPos.asLong(section.x, section.y, section.z);
        ChunkRendererRegion region = regions.build(world, key);
        MinecraftClient client = MinecraftClient.getInstance();
        SectionBuilder builder = new SectionBuilder(client.getBlockRenderManager(), client.getBlockEntityRenderDispatcher());
        int now = round;
        section.busy = true;
        section.old = false;
        busy++;
        work.execute(() -> {
            Map<BlockRenderLayer, ByteBuffer> corners = new EnumMap<>(BlockRenderLayer.class);
            List<BlockEntity> things = List.of();
            try {
                if (memory == null) memory = new BlockBufferAllocatorStorage();
                SectionBuilder.RenderData data = builder.build(ChunkSectionPos.from(key), region, VertexSorter.byDistance(0, 0, 0), memory);
                data.buffers.forEach((layer, buffer) -> corners.put(layer, copy(buffer)));
                things = List.copyOf(data.blockEntities);
                data.close();
                memory.clear();
            } catch (RuntimeException e) {
                // The world goes on changing while it's looked at. The next try gets it.
                OPhone.LOG.debug("oPhone's camera couldn't see some blocks", e);
                if (memory != null) memory.reset();
            }
            built.add(new Built(now, section, corners, things));
        });
    }

    /** Shader mods add more to every corner than the game's own shaders want, so only what belongs there is kept. */
    private static ByteBuffer copy(BuiltBuffer buffer) {
        VertexFormat plain = VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL, format = buffer.getDrawParameters().format();
        ByteBuffer from = buffer.getBuffer();
        int size = plain.getVertexSize(), step = format.getVertexSize(), count = from.remaining() / step;
        ByteBuffer to = ByteBuffer.allocateDirect(count * size).order(ByteOrder.nativeOrder());
        if (step == size) return to.put(from.duplicate()).flip();
        for (int i = 0; i < count; i++) {
            for (VertexFormatElement element : plain.getElements()) {
                if (!format.contains(element)) continue;
                to.put(i * size + plain.getOffset(element), from, from.position() + i * step + format.getOffset(element), element.byteSize());
            }
        }
        return to;
    }

    private void take() {
        for (Built one; (one = built.poll()) != null; ) {
            busy--;
            Section section = one.section;
            section.busy = false;
            if (one.round != round) continue;
            section.forget();
            one.corners.forEach((layer, corners) -> {
                if (corners.remaining() == 0) return;
                int count = corners.remaining() / VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL.getVertexSize() / 4 * 6;
                section.parts.put(layer, new Part(RenderSystem.getDevice().createBuffer(() -> "oPhone camera blocks", GpuBuffer.USAGE_VERTEX, corners), count));
            });
            section.things = one.things;
            section.known = true;
            section.made = Util.getMeasuringTimeMs();
        }
    }

    /** Whether everything that was looked at is there. */
    boolean done() {
        return busy == 0;
    }

    /** For good. */
    void stop() {
        work.shutdown();
    }

    void forget() {
        round++;
        world = null;
        sections.values().forEach(Section::forget);
        sections.clear();
    }
}
