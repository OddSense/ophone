package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.RawProjectionMatrix;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.SpriteAtlasTexture;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Somebody standing in a place from {@link Grounds} and looking around. All of it is drawn into one picture that's as large as the glass, and whatever
 * shows it takes the part from the middle that fits, so a small window can grow until it fills the glass and never has to be drawn twice. Nothing in a
 * remembered place moves, so there's only a new picture when the camera does.
 */
final class Around {
    private static final RenderPipeline FIRM = place("around", true), CLEAR = place("around_clear", false),
        SKY = RenderPipeline.builder().withLocation(OPhone.id("pipeline/around_sky")).withVertexShader("core/screenquad").withFragmentShader(OPhone.id("core/around_sky"))
            .withUniform("Place", UniformType.UNIFORM_BUFFER).withoutBlend().withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false).withVertexFormat(VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES).build();

    private static RenderPipeline place(String name, boolean firm) {
        var made = RenderPipeline.builder().withLocation(OPhone.id("pipeline/" + name)).withVertexShader(OPhone.id("core/around")).withFragmentShader(OPhone.id("core/around"))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER).withUniform("Projection", UniformType.UNIFORM_BUFFER).withUniform("Place", UniformType.UNIFORM_BUFFER).withSampler("Sampler0")
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST).withDepthWrite(true).withCull(firm).withVertexFormat(VertexFormats.POSITION_COLOR_TEXTURE_LIGHT, VertexFormat.DrawMode.QUADS);
        return firm ? made.withoutBlend().withShaderDefine("HOLES").build() : made.withBlend(BlendFunction.TRANSLUCENT).build();
    }

    /** How many chunks away everything ends, and where the mist starts and ends that hides it, in blocks. */
    private static final float CHUNKS = 6.2F, MIST = 46, END = 92;
    private static final int SIZE = 5 * 16, AT_ONCE = 4, UPLOADS = 3;
    /** The most pixels, and how many there are for each of the window's as long as that's less. */
    private static final float MOST = 3_600_000, FINE = 2;
    private static final float UP = 88, NEAR = 0.05F;
    private static final long APPEARS = 350_000_000L;
    /** How far a click can go at once. */
    static final float REACH = 44;

    /** The chunks around one, the closest first. */
    private static final List<int[]> RING = new ArrayList<>();

    static {
        for (int z = -7; z <= 7; z++) for (int x = -7; x <= 7; x++) if (Math.hypot(x, z) <= CHUNKS) RING.add(new int[]{x, z});
        RING.sort(Comparator.comparingDouble(at -> Math.hypot(at[0], at[1])));
    }

    /** One chunk of it, on the graphics chip. */
    private static final class Part {
        final int cx, cz;
        @Nullable GpuBuffer firm, clear;
        int firmly, clearly, low, stamp;
        long born;
        @Nullable CompletableFuture<Mason.Built> coming;
        boolean done;

        Part(int cx, int cz) {
            this.cx = cx;
            this.cz = cz;
        }

        void drop() {
            if (firm != null) firm.close();
            if (clear != null) clear.close();
            firm = clear = null;
        }

        void close() {
            drop();
            // Whatever is still being made has to be thrown away once it's done.
            if (coming != null) coming.thenAccept(built -> {
                if (built != null) built.close();
            });
            coming = null;
        }
    }

    private final Grounds grounds;
    private final Map<Long, Part> parts = new HashMap<>();
    private String world = "";
    /** Where the camera's feet are, or null while nobody knows yet. */
    private @Nullable Vector3f feet;
    private @Nullable Footing footing;
    float yaw, pitch, zoom = 1;
    /** Where it's supposed to be, in the middle of finding out where the ground is. */
    private double wantX, wantZ;
    private @Nullable Float wantYaw;
    private boolean wants, lost;
    private @Nullable CompletableFuture<Footing> finding;
    private int findX, findZ;
    /** On the way from one place to the next. */
    private @Nullable Vector3f from, to;
    private long left, lasts;

    Around(Grounds grounds) {
        this.grounds = grounds;
    }

    // ---------------------------------------------------------------- where it is

    /** Goes to the ground at a place. @param yaw which way to look, or null for wherever there's something to see */
    void go(String world, double x, double z, @Nullable Float yaw) {
        if (!world.equals(this.world)) {
            clear();
            feet = null;
            footing = null;
        }
        this.world = world;
        wantX = x;
        wantZ = z;
        wantYaw = yaw;
        wants = true;
        lost = false;
        finding = null;
        from = to = null;
    }

    /** Whether anything's known about what's there. */
    boolean knows(String world, double x, double z) {
        CompletableFuture<Plot> plot = grounds.plot(world, (int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
        return plot != null && plot.getNow(Plot.NOTHING).known();
    }

    /** Whether it isn't clear yet if anything's known about what's there. */
    boolean waits(String world, double x, double z) {
        CompletableFuture<Plot> plot = grounds.plot(world, (int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
        return plot == null || !plot.isDone();
    }

    /** Whether the camera is somewhere, and not still on its way there. */
    boolean stands() {
        return feet != null && !wants;
    }

    /** Nobody can stand anywhere near there. */
    boolean lost() {
        return lost;
    }

    @Nullable Vector3f feet() {
        return feet;
    }

    String world() {
        return world;
    }

    boolean rough() {
        return feet != null && footing != null && footing.rough((int) Math.floor(feet.x), (int) Math.floor(feet.z));
    }

    /** When somebody was there the last time, in minutes, or 0 if nobody knows. */
    int seen() {
        return feet == null ? 0 : grounds.seen(world, (int) Math.floor(feet.x) >> 4, (int) Math.floor(feet.z) >> 4);
    }

    /** Walks there. */
    void walk(Vector3f to) {
        if (feet == null) return;
        from = new Vector3f(feet);
        this.to = to;
        left = System.nanoTime();
        lasts = (long) ((0.45F + 0.022F * from.distance(to)) * 1e9F);
        // Where the ground is around there has to be known once it's arrived.
        find(to.x, to.z);
    }

    boolean walks() {
        return to != null;
    }

    private void find(double x, double z) {
        findX = (int) Math.floor(x) >> 4;
        findZ = (int) Math.floor(z) >> 4;
        finding = null;
        seeks = true;
    }

    private boolean seeks;

    /** What's known around a place, as soon as all of it is there. */
    private @Nullable Plot @Nullable [] plots(int cx, int cz, int far) {
        int wide = 2 * far + 1;
        Plot[] all = new Plot[wide * wide];
        boolean waits = false;
        for (int i = 0; i < all.length; i++) {
            var one = grounds.plot(world, cx + i % wide - far, cz + i / wide - far);
            if (one == null || !one.isDone()) waits = true;
            else all[i] = one.getNow(Plot.NOTHING);
        }
        return waits ? null : all;
    }

    private void search() {
        if (wants && !seeks && finding == null) find(wantX, wantZ);
        if (seeks) {
            Plot[] all = plots(findX, findZ, Footing.CHUNKS);
            if (all == null) return;
            seeks = false;
            int cx = findX, cz = findZ;
            Integer near = near();
            finding = CompletableFuture.supplyAsync(() -> new Footing(all, cx, cz, near), grounds.hands);
        }
        if (finding == null || !finding.isDone()) return;
        Footing found;
        try {
            found = finding.join();
        } catch (CompletionException e) {
            OPhone.LOG.warn("oPhone couldn't find the ground", e);
            finding = null;
            lost = wants;
            wants = false;
            return;
        }
        finding = null;
        footing = found;
        if (!wants) return;
        wants = false;
        float[] view = found.view(wantX, wantZ);
        if (view == null) {
            lost = true;
            return;
        }
        feet = new Vector3f(view[0], view[1], view[2]);
        yaw = wantYaw != null ? wantYaw : view[3];
        pitch = wantYaw != null ? 4 : view[4];
    }

    /** In a world with a roof there's ground above other ground, and the map shows what's the highest under the roof. */
    private @Nullable Integer near() {
        MinecraftClient client = MinecraftClient.getInstance();
        boolean here = client.world != null && world.equals(Atlas.name(client.world));
        if (!(here ? client.world.getDimension().hasCeiling() : world.equals(Pin.NETHER))) return null;
        if (feet != null && !wants) return Math.round(feet.y);
        Integer top = here ? grounds.atlas.top((int) Math.floor(wantX), (int) Math.floor(wantZ)) : null;
        return top == null ? 64 : top + 1;
    }

    // ---------------------------------------------------------------- the finger

    /** A small picture shows more at once, or there would only be a piece of wall in it. */
    private float less = 1;

    /** How many of the glass's pixels away the picture would have to be to look right. */
    private float away() {
        return (77 + Math.max(0, Canvas.WIDTH - 72) * 0.375F) * zoom * less;
    }

    /** What's under the finger stays there, as well as that's possible. */
    void turn(float right, float down, float wide) {
        float by = Canvas.WIDTH / wide / away();
        yaw -= (float) Math.toDegrees(right * by);
        pitch = Math.clamp(pitch - (float) Math.toDegrees(down * by), -UP, UP);
    }

    void closer(float by) {
        zoom = Within.of(zoom * by, 0.75F, 5);
    }

    private final Vector3f right = new Vector3f(), up = new Vector3f(), ahead = new Vector3f();

    private Matrix4f turned() {
        Matrix4f turned = new Matrix4f().rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw + 180));
        right.set(turned.m00(), turned.m10(), turned.m20());
        up.set(turned.m01(), turned.m11(), turned.m21());
        ahead.set(-turned.m02(), -turned.m12(), -turned.m22());
        return turned;
    }

    private Vector3f eye() {
        return new Vector3f(feet).add(0, Footing.EYE, 0);
    }

    /** The ground that somebody would walk to who clicks there. @param on where it's shown on the glass */
    @Nullable Vector3f aim(Vector2f at, Bloom.Plate on) {
        if (feet == null || footing == null || walks()) return null;
        turned();
        float by = Canvas.WIDTH / on.wide(), x = (at.x - on.x() - on.wide() / 2) * by, y = (at.y - on.y() - on.high() / 2) * by;
        Vector3f way = new Vector3f(ahead).mul(away()).add(new Vector3f(right).mul(x)).sub(new Vector3f(up).mul(y)).normalize(), hit = footing.hit(eye(), way, REACH);
        if (hit == null) return null;
        // A little back from a wall, so it's in front of that and not on top of it.
        Vector3f ground = footing.ground(hit.x - way.x * 0.3, hit.z - way.z * 0.3, hit.y);
        return ground == null || ground.distance(feet) < 1 || Math.hypot(ground.x - hit.x, ground.z - hit.z) > 7 ? null : ground;
    }

    /** Where a place is on the glass, or null behind the camera. */
    @Nullable Vector2f show(Vector3f place, Bloom.Plate on) {
        if (feet == null) return null;
        Vector3f far = new Vector3f(place).sub(eye());
        float front = far.dot(ahead), by = away() * on.wide() / Canvas.WIDTH;
        return front < 0.2F ? null : new Vector2f(on.x() + on.wide() / 2 + far.dot(right) / front * by, on.y() + on.high() / 2 - far.dot(up) / front * by);
    }

    // ---------------------------------------------------------------- how it gets on the graphics chip

    private static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    private long checked;
    private int version, looks;

    private void build() {
        if (feet == null) return;
        int cx = (int) Math.floor(feet.x) >> 4, cz = (int) Math.floor(feet.z) >> 4, busy = 0, uploads = 0, asked = 0;
        long now = System.nanoTime();
        for (var all = parts.values().iterator(); all.hasNext(); ) {
            Part part = all.next();
            if (Math.hypot(part.cx - cx, part.cz - cz) > CHUNKS + 2) {
                part.close();
                all.remove();
                version++;
            } else if (part.coming != null) {
                if (!part.coming.isDone()) busy++;
                else if (uploads < UPLOADS) {
                    uploads++;
                    take(part, now);
                }
            }
        }
        boolean check = now - checked > 1_000_000_000L;
        if (check) checked = now;
        for (int[] at : RING) {
            if (busy >= AT_ONCE || asked > 8) break;
            int x = cx + at[0], z = cz + at[1];
            Part part = parts.get(key(x, z));
            if (part != null && (part.coming != null || part.done && (!check || part.stamp == stamp(x, z)))) continue;
            Plot[] nine = plots(x, z, 1);
            if (nine == null) {
                asked++;
                continue;
            }
            if (part == null) parts.put(key(x, z), part = new Part(x, z));
            part.stamp = stamp(x, z);
            part.low = nine[4].low;
            if (!nine[4].known()) {
                part.done = true;
                continue;
            }
            busy++;
            part.coming = CompletableFuture.supplyAsync(() -> Mason.build(grounds.atlas.blocks, nine, x, z), grounds.hands).exceptionally(e -> {
                OPhone.LOG.warn("oPhone couldn't build a place again", e);
                return null;
            });
        }
    }

    private int stamp(int cx, int cz) {
        int all = 0;
        for (int i = 0; i < 9; i++) all += grounds.stamp(world, cx + i % 3 - 1, cz + i / 3 - 1);
        return all;
    }

    private void take(Part part, long now) {
        Mason.Built built = part.coming.join();
        part.coming = null;
        // Only what wasn't there before comes out of the mist.
        if (!part.done) part.born = now;
        part.done = true;
        version++;
        if (built == null) return;
        part.drop();
        part.firmly = part.clearly = 0;
        try {
            if (built.firm() != null) {
                part.firm = upload(built.firm());
                part.firmly = built.firm().getDrawParameters().indexCount();
            }
            if (built.clear() != null) {
                part.clear = upload(built.clear());
                part.clearly = built.clear().getDrawParameters().indexCount();
            }
        } finally {
            built.close();
        }
    }

    private static GpuBuffer upload(BuiltBuffer corners) {
        return RenderSystem.getDevice().createBuffer(() -> "oPhone place", GpuBuffer.USAGE_VERTEX, corners.getBuffer());
    }

    /** Whether there's already enough of it to be looked at. */
    boolean ready() {
        if (feet == null) return false;
        int cx = (int) Math.floor(feet.x) >> 4, cz = (int) Math.floor(feet.z) >> 4;
        for (int[] at : RING) {
            if (Math.hypot(at[0], at[1]) > 1.5) return true;
            Part part = parts.get(key(cx + at[0], cz + at[1]));
            if (part == null || !part.done) return false;
        }
        return true;
    }

    /** Whether all of it is there, for tests. */
    boolean whole() {
        if (feet == null || wants) return false;
        int cx = (int) Math.floor(feet.x) >> 4, cz = (int) Math.floor(feet.z) >> 4;
        long now = System.nanoTime();
        for (int[] at : RING) {
            Part part = parts.get(key(cx + at[0], cz + at[1]));
            if (part == null || !part.done || now - part.born < APPEARS) return false;
        }
        return true;
    }

    // ---------------------------------------------------------------- the picture

    private @Nullable GpuTexture color, depth;
    private @Nullable GpuTextureView colorView, depthView;
    private @Nullable GpuBuffer numbers;
    private @Nullable RawProjectionMatrix lens;
    /** Everything that decides what the picture looks like, as it was for the last one. */
    private float[] drawn = new float[0];
    private boolean appears;
    /** Pictures of another size from before, and when the last one of them was given up. */
    private final List<Runnable> old = new ArrayList<>();
    private long swept;

    /** Once for every picture of the phone, whether it's seen or not. */
    void move() {
        // Another resource pack, where every texture is somewhere else.
        if (looks != grounds.atlas.blocks.version) {
            looks = grounds.atlas.blocks.version;
            clear();
        }
        search();
        if (to != null && from != null) {
            float part = Math.clamp((System.nanoTime() - left) / (float) lasts, 0, 1), soft = part * part * (3 - 2 * part);
            feet = new Vector3f(from).lerp(to, soft);
            if (part == 1) from = to = null;
        }
        build();
    }

    /** As much of it as fits. @param dark how dark it is outside, from 0 to 1 */
    void draw(Canvas c, Bloom.Plate on, float dark, int tint) {
        float by = Canvas.WIDTH / on.wide(), high = Math.min(1, on.high() * by / Canvas.HEIGHT);
        less = 0.25F + 0.75F * (float) Math.sqrt(Math.min(1, on.high() / Canvas.HEIGHT));
        int width, height;
        float scale = Math.min(c.paint.scale() * FINE, (float) Math.sqrt(MOST / Canvas.WIDTH / Canvas.HEIGHT));
        // In steps, so it isn't made anew with every picture while the phone comes closer.
        int fine = Math.max(2, (int) Math.ceil(scale / 2) * 2);
        width = Canvas.WIDTH * fine;
        height = Canvas.HEIGHT * fine;
        // What's only there to be behind glass is drawn in another size, in the same moment.
        if (Canvas.bare && color != null) {
            width = color.getWidth(0);
            height = color.getHeight(0);
        }
        paint(width, height, high, dark);
        c.image(colorView, FilterMode.LINEAR, on.x(), on.y(), on.wide(), on.high(), on.round(), 0, 0.5F + high / 2, 1, 0.5F - high / 2, tint);
    }

    private void paint(int width, int height, float high, float dark) {
        prepare(width, height);
        Vector3f eye = feet == null ? new Vector3f(0, 64, 0) : eye();
        float[] now = {width, height, eye.x, eye.y, eye.z, yaw, pitch, zoom * less, Canvas.WIDTH, Canvas.HEIGHT, high, dark, version};
        if (!appears && java.util.Arrays.equals(now, drawn)) return;
        drawn = now;
        appears = false;
        Matrix4f turned = turned();
        float away = away(), tall = Canvas.HEIGHT / 2F / away, wide = Canvas.WIDTH / 2F / away;
        var device = RenderSystem.getDevice();
        if (numbers == null) {
            numbers = device.createBuffer(() -> "oPhone place", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, SIZE);
            lens = new RawProjectionMatrix("oPhone place");
        }
        // The clouds are the same again after that many blocks, which keeps the numbers small.
        float round = 12 * 5 * 1024;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            device.createCommandEncoder().writeToBuffer(numbers.slice(), Std140Builder.onStack(stack, SIZE)
                .putVec4(right.x * wide, right.y * wide, right.z * wide, 0).putVec4(up.x * tall, up.y * tall, up.z * tall, 0).putVec4(ahead.x, ahead.y, ahead.z, 0)
                .putVec4(dark, kind(), MIST, END).putVec4(eye.x % round, eye.y, eye.z % round, 0).get());
        }
        GpuBufferSlice through = lens.set(new Matrix4f().setPerspective((float) (2 * Math.atan(tall)), (float) width / height, NEAR, 400));
        record Piece(GpuBufferSlice where, Part part) {
        }
        List<Piece> pieces = new ArrayList<>();
        long time = System.nanoTime();
        if (feet != null) for (Part part : parts.values()) {
            if (part.firm == null && part.clear == null || !inside(part, eye, wide)) continue;
            float there = Math.clamp((time - part.born) / (float) APPEARS, 0, 1);
            if (there < 1) appears = true;
            pieces.add(new Piece(RenderSystem.getDynamicUniforms().write(turned, new Vector4f(1, 1, 1, there), new Vector3f(part.cx * 16 - eye.x, part.low - eye.y, part.cz * 16 - eye.z), new Matrix4f()), part));
        }
        pieces.sort(Comparator.comparingDouble(one -> Math.hypot(one.part.cx * 16 + 8 - eye.x, one.part.cz * 16 + 8 - eye.z)));
        int most = 0;
        for (Piece one : pieces) most = Math.max(most, Math.max(one.part.firmly, one.part.clearly));
        var order = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
        GpuBuffer indexes = most == 0 ? null : order.getIndexBuffer(most);
        var atlas = MinecraftClient.getInstance().getTextureManager().getTexture(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
        var sampler = RenderSystem.getSamplerCache().get(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.NEAREST, true);
        int band = Math.min(height, (int) Math.ceil(height * high / 2) * 2 + 4), start = (height - band) / 2;
        try (RenderPass pass = device.createCommandEncoder().createRenderPass(() -> "oPhone place", colorView, OptionalInt.empty(), depthView, OptionalDouble.of(1))) {
            if (band < height) pass.enableScissor(0, start, width, band);
            pass.setPipeline(SKY);
            pass.setUniform("Place", numbers.slice());
            pass.draw(0, 3);
            for (int step = 0; step < 2 && !pieces.isEmpty(); step++) {
                boolean firm = step == 0;
                pass.setPipeline(firm ? FIRM : CLEAR);
                pass.setUniform("Place", numbers.slice());
                pass.setUniform("Projection", through);
                pass.bindTexture("Sampler0", atlas.getGlTextureView(), sampler);
                pass.setIndexBuffer(indexes, order.getIndexType());
                // What's solid hides what's behind it, so the nearest comes first, and what can be seen through goes on top of what's behind it.
                for (int i = 0; i < pieces.size(); i++) {
                    Piece one = pieces.get(firm ? i : pieces.size() - 1 - i);
                    GpuBuffer corners = firm ? one.part.firm : one.part.clear;
                    if (corners == null) continue;
                    pass.setUniform("DynamicTransforms", one.where);
                    pass.setVertexBuffer(0, corners);
                    pass.drawIndexed(0, 0, firm ? one.part.firmly : one.part.clearly, 1);
                }
            }
        }
    }

    private int kind() {
        return world.equals(Pin.NETHER) ? 1 : world.equals(Pin.END) ? 2 : 0;
    }

    /** Whether any of it could be in the picture. Only to the sides, as most places are as flat as that. */
    private boolean inside(Part part, Vector3f eye, float wide) {
        float x = part.cx * 16 + 8 - eye.x, z = part.cz * 16 + 8 - eye.z, far = (float) Math.hypot(x, z);
        if (far < 30 || Math.abs(pitch) > 40) return true;
        double to = Math.toDegrees(Math.atan2(-x, z)) - yaw, off = Math.abs(to - 360 * Math.round(to / 360));
        // Looking up or down, more of it is in the corners.
        return off < Math.toDegrees(Math.atan(wide / Math.cos(Math.toRadians(pitch)) * 1.6)) + Math.toDegrees(Math.asin(Math.min(1, 12 / far)));
    }

    private void prepare(int width, int height) {
        long now = System.nanoTime();
        if (now - swept > 1_000_000_000L) {
            old.forEach(Runnable::run);
            old.clear();
        }
        if (color != null && (color.getWidth(0) != width || color.getHeight(0) != height)) forget();
        if (color != null) return;
        var device = RenderSystem.getDevice();
        color = Gauge.texture("place", width, height);
        depth = device.createTexture("oPhone place depth", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST, TextureFormat.DEPTH32, width, height, 1, 1);
        colorView = device.createTextureView(color);
        depthView = device.createTextureView(depth);
        drawn = new float[0];
    }

    private void forget() {
        if (color == null) return;
        // It might still be on its way to the window in this moment.
        GpuTexture was = color, deep = depth;
        GpuTextureView seen = colorView, deepSeen = depthView;
        old.add(() -> {
            seen.close();
            deepSeen.close();
            was.close();
            deep.close();
        });
        swept = System.nanoTime();
        color = depth = null;
        colorView = depthView = null;
    }

    private void clear() {
        parts.values().forEach(Part::close);
        parts.clear();
        version++;
    }

    /** Gives back all that it has on the graphics chip. */
    void close() {
        clear();
        forget();
        if (numbers != null) {
            numbers.close();
            lens.close();
        }
        numbers = null;
        lens = null;
        world = "";
        feet = null;
        footing = null;
        wants = seeks = lost = false;
        finding = null;
        from = to = null;
    }
}
